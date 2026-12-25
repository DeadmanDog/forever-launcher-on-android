/* KGSL performance counters for the HUD and diagnostics: the GPU's own cycle counter, where sysfs clock files are denied
 * (RedMagic 12 Pro / Adreno 850). Read-only: reserves counters with IOCTL_KGSL_PERFCOUNTER_GET and reads them. */
#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include "msm_kgsl.h"

#define SLOTS 3
static const unsigned groups[SLOTS] = { KGSL_PERFCOUNTER_GROUP_CP, KGSL_PERFCOUNTER_GROUP_CP, KGSL_PERFCOUNTER_GROUP_ALWAYSON };
static const unsigned countables[SLOTS] = { 0, 1, 0 };
static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static int fd = -2;
static int reserved[SLOTS];
static unsigned offsets[SLOTS];
static unsigned offsets_hi[SLOTS];
static char gpu_status[200];
static int gpu_state;
static unsigned gpu_ctx, gpu_obj;
static uint64_t gpu_addr;
static volatile uint32_t *gpu_map;

#define CP_REG_TO_MEM 0x3e
#define RESULT_DWORD 3840
#define GPU_BUF_BYTES 16384
#define NOP_DWORDS 2048
#define CP_NOP 0x10
#define CP_INDIRECT_BUFFER 0x3f
#define NOP_IB_DWORD 512
#define NOP_IB_CALLS 48
#define MIN_AO_TICKS 1000

static unsigned odd_parity(unsigned v)
{
    v ^= v >> 16;
    v ^= v >> 8;
    v ^= v >> 4;
    v &= 0xf;
    return (~0x6996 >> v) & 1;
}

static uint32_t pkt7(unsigned opcode, unsigned count)
{
    return 0x70000000u | count | (odd_parity(count) << 15) | ((opcode & 0x7f) << 16) | (odd_parity(opcode) << 23);
}

static int gpu_setup_locked(void)
{
    struct kgsl_drawctxt_create ctx = { .flags = KGSL_CONTEXT_SAVE_GMEM | KGSL_CONTEXT_NO_GMEM_ALLOC | KGSL_CONTEXT_PREAMBLE };
    if (ioctl(fd, IOCTL_KGSL_DRAWCTXT_CREATE, &ctx)) {
        snprintf(gpu_status, sizeof(gpu_status), "context: %s", strerror(errno));
        return -1;
    }
    gpu_ctx = ctx.drawctxt_id;
    struct kgsl_gpuobj_alloc alloc = { .size = GPU_BUF_BYTES, .flags = (uint64_t)KGSL_CACHEMODE_UNCACHED << KGSL_CACHEMODE_SHIFT };
    if (ioctl(fd, IOCTL_KGSL_GPUOBJ_ALLOC, &alloc)) {
        snprintf(gpu_status, sizeof(gpu_status), "alloc: %s", strerror(errno));
        return -1;
    }
    gpu_obj = alloc.id;
    struct kgsl_gpuobj_info info = { .id = alloc.id };
    if (ioctl(fd, IOCTL_KGSL_GPUOBJ_INFO, &info)) {
        snprintf(gpu_status, sizeof(gpu_status), "info: %s", strerror(errno));
        return -1;
    }
    gpu_addr = info.gpuaddr;
    void *map = mmap(NULL, GPU_BUF_BYTES, PROT_READ | PROT_WRITE, MAP_SHARED, fd, (off_t)alloc.id << 12);
    if (map == MAP_FAILED) {
        snprintf(gpu_status, sizeof(gpu_status), "mmap: %s", strerror(errno));
        return -1;
    }
    gpu_map = map;
    unsigned nop = NOP_IB_DWORD;
    gpu_map[nop++] = pkt7(CP_NOP, NOP_DWORDS);
    for (int k = 0; k < NOP_DWORDS; k++) gpu_map[nop++] = 0;
    uint64_t nop_addr = gpu_addr + NOP_IB_DWORD * 4u;
    unsigned n = 0;
    for (int pass = 0; pass < 2; pass++) {
        if (pass) {
            for (int c = 0; c < NOP_IB_CALLS; c++) {
                gpu_map[n++] = pkt7(CP_INDIRECT_BUFFER, 3);
                gpu_map[n++] = (uint32_t)nop_addr;
                gpu_map[n++] = (uint32_t)(nop_addr >> 32);
                gpu_map[n++] = NOP_DWORDS + 1;
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            unsigned regs[2] = { offsets[i], offsets_hi[i] };
            for (int h = 0; h < 2; h++) {
                uint64_t dest = gpu_addr + (RESULT_DWORD + pass * SLOTS * 2 + i * 2 + h) * 4u;
                gpu_map[n++] = pkt7(CP_REG_TO_MEM, 3);
                gpu_map[n++] = (regs[h] & 0x3ffff) | (1u << 18);
                gpu_map[n++] = (uint32_t)dest;
                gpu_map[n++] = (uint32_t)(dest >> 32);
            }
        }
    }
    gpu_map[RESULT_DWORD - 1] = n;
    return 0;
}

static int gpu_read_locked(jlong *values, jlong *mhz)
{
    if (gpu_state < 0) return -1;
    if (gpu_state == 0) {
        for (int i = 0; i < SLOTS; i++)
            if (!reserved[i]) {
                snprintf(gpu_status, sizeof(gpu_status), "counter %d not reserved", i);
                gpu_state = -1;
                return -1;
            }
        if (gpu_setup_locked()) { gpu_state = -1; return -1; }
        gpu_state = 1;
    }
    for (int i = 0; i < SLOTS * 4; i++) gpu_map[RESULT_DWORD + i] = 0xffffffffu;
    struct kgsl_command_object cmd = { .gpuaddr = gpu_addr, .size = gpu_map[RESULT_DWORD - 1] * 4u, .flags = KGSL_CMDLIST_IB, .id = gpu_obj };
    struct kgsl_gpu_command req = { .flags = KGSL_CMDBATCH_SUBMIT_IB_LIST, .cmdlist = (uintptr_t)&cmd, .cmdsize = sizeof(cmd),
                                    .numcmds = 1, .context_id = gpu_ctx };
    if (ioctl(fd, IOCTL_KGSL_GPU_COMMAND, &req)) {
        snprintf(gpu_status, sizeof(gpu_status), "submit: %s", strerror(errno));
        gpu_state = -1;
        return -1;
    }
    struct kgsl_device_waittimestamp_ctxtid wait = { .context_id = gpu_ctx, .timestamp = req.timestamp, .timeout = 200 };
    int ret;
    do ret = ioctl(fd, IOCTL_KGSL_DEVICE_WAITTIMESTAMP_CTXTID, &wait); while (ret && errno == EINTR);
    if (ret) {
        snprintf(gpu_status, sizeof(gpu_status), "wait: %s", strerror(errno));
        gpu_state = -1;
        return -1;
    }
    uint64_t first[SLOTS], second[SLOTS];
    for (int pass = 0; pass < 2; pass++)
        for (int i = 0; i < SLOTS; i++) {
            uint32_t lo = gpu_map[RESULT_DWORD + pass * SLOTS * 2 + i * 2], hi = gpu_map[RESULT_DWORD + pass * SLOTS * 2 + i * 2 + 1];
            if (lo == 0xffffffffu && hi == 0xffffffffu) {
                snprintf(gpu_status, sizeof(gpu_status), "no data written");
                gpu_state = -1;
                return -1;
            }
            (pass ? second : first)[i] = ((uint64_t)hi << 32) | lo;
        }
    for (int i = 0; i < SLOTS; i++) values[i + 1] = (jlong)second[i];
    *mhz = -1;
    uint64_t ticks = second[SLOTS - 1] - first[SLOTS - 1];
    if (second[SLOTS - 1] > first[SLOTS - 1] && ticks >= MIN_AO_TICKS) {
        for (int i = 0; i < SLOTS - 1; i++) {
            if (second[i] <= first[i]) continue;
            jlong value = (jlong)((second[i] - first[i]) * 192ull / (ticks * 10ull));
            if (value >= 1 && value <= 4000 && value > *mhz) *mhz = value;
        }
    }
    snprintf(gpu_status, sizeof(gpu_status), "ok cp0=%llu..%llu cp1=%llu..%llu ao_ticks=%llu mhz=%lld",
             (unsigned long long)first[0], (unsigned long long)second[0], (unsigned long long)first[1], (unsigned long long)second[1],
             (unsigned long long)ticks, (long long)*mhz);
    return 0;
}
static char status[256];
static char read_status[256];

static void open_locked(void)
{
    if (fd != -2) return;
    fd = open("/dev/kgsl-3d0", O_RDWR | O_CLOEXEC);
    if (fd < 0) {
        snprintf(status, sizeof(status), "open /dev/kgsl-3d0: %s", strerror(errno));
        fd = -1;
        return;
    }
    size_t used = 0;
    for (int i = 0; i < SLOTS; i++) {
        struct kgsl_perfcounter_get get = { .groupid = groups[i], .countable = countables[i] };
        int ok = ioctl(fd, IOCTL_KGSL_PERFCOUNTER_GET, &get) == 0;
        reserved[i] = ok;
        offsets[i] = ok ? get.offset : 0;
        offsets_hi[i] = ok ? get.offset_hi : 0;
        if (ok)
            used += snprintf(status + used, sizeof(status) - used, "%sg%u/c%u=ok@0x%x", i ? " " : "", groups[i], countables[i], get.offset);
        else
            used += snprintf(status + used, sizeof(status) - used, "%sg%u/c%u=%s", i ? " " : "", groups[i], countables[i], strerror(errno));
        if (used >= sizeof(status)) break;
    }
}

JNIEXPORT jstring JNICALL
Java_app_gamenative_ui_widget_KgslCounters_nativeStatus(JNIEnv *env, jclass cls)
{
    (void)cls;
    pthread_mutex_lock(&lock);
    open_locked();
    char text[540];
    snprintf(text, sizeof(text), "%s; last read: %s; gpu read: %s", status, read_status[0] ? read_status : "none yet",
             gpu_status[0] ? gpu_status : "not used");
    jstring result = (*env)->NewStringUTF(env, text);
    pthread_mutex_unlock(&lock);
    return result;
}

/* [CLOCK_MONOTONIC ns, CP countable 0, CP countable 1, always-on, GPU MHz measured inside one GPU-side read]; -1 when not available. */
JNIEXPORT jlongArray JNICALL
Java_app_gamenative_ui_widget_KgslCounters_nativeRead(JNIEnv *env, jclass cls)
{
    (void)cls;
    jlong values[SLOTS + 2];
    values[SLOTS + 1] = -1;
    pthread_mutex_lock(&lock);
    open_locked();
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    values[0] = (jlong)ts.tv_sec * 1000000000LL + ts.tv_nsec;
    size_t used = 0;
    int failed = 0;
    for (int i = 0; i < SLOTS; i++) {
        values[i + 1] = -1;
        if (fd < 0 || !reserved[i]) continue;
        struct kgsl_perfcounter_read_group group = { .groupid = groups[i], .countable = countables[i] };
        struct kgsl_perfcounter_read read = { .reads = &group, .count = 1 };
        if (ioctl(fd, IOCTL_KGSL_PERFCOUNTER_READ, &read) == 0) {
            values[i + 1] = (jlong)group.value;
            used += snprintf(read_status + used, sizeof(read_status) - used, "%sg%u/c%u=%llu", used ? " " : "", groups[i],
                             countables[i], (unsigned long long)group.value);
        } else {
            failed = 1;
            used += snprintf(read_status + used, sizeof(read_status) - used, "%sg%u/c%u=%s", used ? " " : "", groups[i],
                             countables[i], strerror(errno));
        }
        if (used >= sizeof(read_status)) used = sizeof(read_status) - 1;
    }
    if (failed && fd >= 0) {
        struct kgsl_perfcounter_read_group all[SLOTS];
        unsigned map[SLOTS], n = 0;
        for (int i = 0; i < SLOTS; i++)
            if (reserved[i]) { all[n] = (struct kgsl_perfcounter_read_group){ .groupid = groups[i], .countable = countables[i] }; map[n++] = i; }
        struct kgsl_perfcounter_read read = { .reads = all, .count = n };
        if (n && ioctl(fd, IOCTL_KGSL_PERFCOUNTER_READ, &read) == 0) {
            for (unsigned k = 0; k < n; k++) values[map[k] + 1] = (jlong)all[k].value;
            snprintf(read_status + used, sizeof(read_status) - used, " combined=ok");
        } else if (n) {
            snprintf(read_status + used, sizeof(read_status) - used, " combined=%s", strerror(errno));
            jlong gpu[SLOTS + 1];
            jlong mhz = -1;
            if (gpu_read_locked(gpu, &mhz) == 0) {
                values[SLOTS + 1] = mhz;
                clock_gettime(CLOCK_MONOTONIC, &ts);
                values[0] = (jlong)ts.tv_sec * 1000000000LL + ts.tv_nsec;
                for (int i = 0; i < SLOTS; i++) values[i + 1] = gpu[i + 1];
            }
        }
    }
    pthread_mutex_unlock(&lock);
    jlongArray result = (*env)->NewLongArray(env, SLOTS + 2);
    if (result) (*env)->SetLongArrayRegion(env, result, 0, SLOTS + 2, values);
    return result;
}
