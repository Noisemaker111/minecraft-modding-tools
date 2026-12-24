/* JVMTI counter for the real boundary a running game crosses, at close to full JIT speed (Linux x86-64).
 *
 * Every native method is counted by a few instructions placed in front of its bound address (NativeMethodBind).
 * LWJGL functions that are plain Java wrappers around a function pointer, and the two Minecraft phase markers, are
 * counted by breakpoints, which only slow those methods. Counts are per phase: before Minecraft.<init>, during it,
 * after the first runTick. A JDK native the JIT replaces with an intrinsic stops counting once compiled.
 *
 * Options: out=FILE,watch=FILE (owner<TAB>name<TAB>desc per line),init=owner.name,loop=owner.name */
#include <jvmti.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>

#define MAX_METHODS 60000
#define SLOTS (1u << 17)

typedef struct {
    jmethodID id;
    int native, marker;
    uint64_t counts[4]; /* three phases, then the order of the first call */
} Method;

static Method methods[MAX_METHODS];
static int method_count;
static Method *by_id[SLOTS];
static volatile int32_t phase;
static uint64_t order;
static uint8_t *stubs;
static size_t stubs_used, stubs_size = 16u << 20;
static char out_path[4096], watch_path[4096], init_marker[512], loop_marker[512];
static char **watched;
static size_t watched_count;
static jvmtiEnv *ti;
static jrawMonitorID lock, dumping;

static Method *method_for(jmethodID id) {
    size_t i = (size_t)(((uintptr_t)id >> 3) * 2654435761u) & (SLOTS - 1);
    while (by_id[i]) {
        if (by_id[i]->id == id) return by_id[i];
        i = (i + 1) & (SLOTS - 1);
    }
    if (method_count >= MAX_METHODS) return NULL;
    Method *m = &methods[method_count++];
    m->id = id;
    by_id[i] = m;
    return m;
}

static uint8_t *put(uint8_t *at, const char *bytes, size_t n) {
    memcpy(at, bytes, n);
    return at + n;
}

static uint8_t *put64(uint8_t *at, const void *value) {
    uint64_t v = (uint64_t)(uintptr_t)value;
    memcpy(at, &v, 8);
    return at + 8;
}

/* Counts the call, then jumps to the real function. Touches only rax and r11, which carry no arguments. */
static void *counting_stub(Method *m, void *target) {
    if (stubs_used + 96 > stubs_size) return target;
    uint8_t *start = stubs + stubs_used, *p = start;
    p = put(p, "\x48\xb8", 2); p = put64(p, (const void *)&phase);       /* mov rax, &phase */
    p = put(p, "\x48\x63\x00", 3);                                       /* movsxd rax, [rax] */
    p = put(p, "\x49\xbb", 2); p = put64(p, m->counts);                  /* mov r11, counts */
    p = put(p, "\xf0\x49\xff\x04\xc3", 5);                               /* lock inc qword [r11+rax*8] */
    p = put(p, "\x49\x83\x7b\x18\x00\x75\x15", 7);                       /* first set? skip 21 bytes */
    p = put(p, "\x48\xb8", 2); p = put64(p, &order);                     /* mov rax, &order */
    p = put(p, "\xf0\x48\xff\x00\x48\x8b\x00\x49\x89\x43\x18", 11);      /* lock inc; load; store first */
    p = put(p, "\x48\xb8", 2); p = put64(p, target);                     /* mov rax, target */
    p = put(p, "\xff\xe0", 2);                                           /* jmp rax */
    stubs_used += ((size_t)(p - start) + 15) & ~(size_t)15;
    return start;
}

static void JNICALL bound(jvmtiEnv *env, JNIEnv *jni, jthread thread, jmethodID id, void *address, void **replacement) {
    (void)jni;
    (void)thread;
    (*env)->RawMonitorEnter(env, lock);
    Method *m = method_for(id);
    if (m) {
        m->native = 1;
        *replacement = counting_stub(m, address);
    }
    (*env)->RawMonitorExit(env, lock);
}

static int compare_text(const void *a, const void *b) { return strcmp(*(char *const *)a, *(char *const *)b); }

static void JNICALL prepared(jvmtiEnv *env, JNIEnv *jni, jthread thread, jclass cls) {
    (void)jni;
    (void)thread;
    char *sig = NULL;
    if ((*env)->GetClassSignature(env, cls, &sig, NULL) != JVMTI_ERROR_NONE) return;
    char owner[768];
    snprintf(owner, sizeof owner, "%.*s", (int)strlen(sig) - 2, sig + 1);
    (*env)->Deallocate(env, (unsigned char *)sig);
    size_t length = strlen(owner);
    int lwjgl = !strncmp(owner, "org/lwjgl/", 10);
    int marked = (!strncmp(init_marker, owner, length) && init_marker[length] == '.')
                 || (!strncmp(loop_marker, owner, length) && loop_marker[length] == '.');
    if (!lwjgl && !marked) return;
    jint count = 0;
    jmethodID *ids = NULL;
    if ((*env)->GetClassMethods(env, cls, &count, &ids) != JVMTI_ERROR_NONE) return;
    for (jint i = 0; i < count; i++) {
        char *name = NULL, *desc = NULL, key[2048];
        jboolean native = 0;
        if ((*env)->GetMethodName(env, ids[i], &name, &desc, NULL) != JVMTI_ERROR_NONE) continue;
        (*env)->IsMethodNative(env, ids[i], &native);
        snprintf(key, sizeof key, "%s.%s", owner, name);
        int marker = !strcmp(key, init_marker) ? 1 : !strcmp(key, loop_marker) ? 2 : 0;
        snprintf(key, sizeof key, "%s\t%s\t%s", owner, name, desc);
        char *wanted = key;
        if (!native && (marker || bsearch(&wanted, watched, watched_count, sizeof *watched, compare_text))) {
            (*env)->RawMonitorEnter(env, lock);
            Method *m = method_for(ids[i]);
            if (m) m->marker = marker;
            (*env)->RawMonitorExit(env, lock);
            (*env)->SetBreakpoint(env, ids[i], 0);
        }
        (*env)->Deallocate(env, (unsigned char *)name);
        (*env)->Deallocate(env, (unsigned char *)desc);
    }
    (*env)->Deallocate(env, (unsigned char *)ids);
}

static void JNICALL breakpoint(jvmtiEnv *env, JNIEnv *jni, jthread thread, jmethodID id, jlocation location) {
    (void)jni;
    (void)thread;
    (void)location;
    (*env)->RawMonitorEnter(env, lock);
    Method *m = method_for(id);
    if (m) {
        if (m->marker > phase) phase = m->marker;
        if (!m->counts[3]) m->counts[3] = __atomic_add_fetch(&order, 1, __ATOMIC_RELAXED);
        m->counts[phase]++;
    }
    (*env)->RawMonitorExit(env, lock);
}

static void dump(JNIEnv *jni) {
    (*ti)->RawMonitorEnter(ti, dumping);
    char tmp[4200];
    snprintf(tmp, sizeof tmp, "%s.part", out_path);
    FILE *f = fopen(tmp, "w");
    if (f) {
        fprintf(f, "#phase\t%d\n", phase);
        (*ti)->RawMonitorEnter(ti, lock);
        int count = method_count;
        (*ti)->RawMonitorExit(ti, lock);
        for (int i = 0; i < count; i++) {
            Method *m = &methods[i];
            if (!m->counts[3]) continue;
            jclass cls = NULL;
            char *sig = NULL, *name = NULL, *desc = NULL;
            if ((*ti)->GetMethodDeclaringClass(ti, m->id, &cls) == JVMTI_ERROR_NONE
                && (*ti)->GetClassSignature(ti, cls, &sig, NULL) == JVMTI_ERROR_NONE
                && (*ti)->GetMethodName(ti, m->id, &name, &desc, NULL) == JVMTI_ERROR_NONE) {
                fprintf(f, "%.*s\t%s\t%s\t%d\t%llu\t%llu\t%llu\t%llu\n", (int)strlen(sig) - 2, sig + 1, name, desc, m->native,
                        (unsigned long long)m->counts[3], (unsigned long long)m->counts[0], (unsigned long long)m->counts[1],
                        (unsigned long long)m->counts[2]);
            }
            if (sig) (*ti)->Deallocate(ti, (unsigned char *)sig);
            if (name) (*ti)->Deallocate(ti, (unsigned char *)name);
            if (desc) (*ti)->Deallocate(ti, (unsigned char *)desc);
            if (cls) (*jni)->DeleteLocalRef(jni, cls);
        }
        fclose(f);
        rename(tmp, out_path);
    }
    (*ti)->RawMonitorExit(ti, dumping);
}

/* Rewrites the file every two seconds so the caller sees the phase change. */
static void JNICALL reporter(jvmtiEnv *env, JNIEnv *jni, void *unused) {
    (void)unused;
    jrawMonitorID tick;
    (*env)->CreateRawMonitor(env, "mmt-tick", &tick);
    for (;;) {
        (*env)->RawMonitorEnter(env, tick);
        (*env)->RawMonitorWait(env, tick, 2000);
        (*env)->RawMonitorExit(env, tick);
        dump(jni);
    }
}

static void JNICALL started(jvmtiEnv *env, JNIEnv *jni, jthread thread) {
    (void)thread;
    jclass type = (*jni)->FindClass(jni, "java/lang/Thread");
    jmethodID make = (*jni)->GetMethodID(jni, type, "<init>", "()V");
    jobject agent_thread = (*jni)->NewObject(jni, type, make);
    (*env)->RunAgentThread(env, agent_thread, reporter, NULL, JVMTI_THREAD_NORM_PRIORITY);
    (*env)->SetEventNotificationMode(env, JVMTI_ENABLE, JVMTI_EVENT_CLASS_PREPARE, NULL);
}

static void JNICALL death(jvmtiEnv *env, JNIEnv *jni) {
    (void)env;
    dump(jni);
}

static void option(const char *options, const char *key, char *out, size_t size) {
    const char *at = strstr(options, key);
    if (!at) return;
    at += strlen(key);
    size_t n = strcspn(at, ",");
    if (n >= size) n = size - 1;
    memcpy(out, at, n);
    out[n] = 0;
}

static void read_watched(void) {
    FILE *f = fopen(watch_path, "r");
    if (!f) return;
    size_t capacity = 0;
    char line[2048];
    while (fgets(line, sizeof line, f)) {
        line[strcspn(line, "\n")] = 0;
        if (!line[0]) continue;
        if (watched_count == capacity) {
            capacity = capacity ? capacity * 2 : 1024;
            watched = realloc(watched, capacity * sizeof *watched);
        }
        watched[watched_count++] = strdup(line);
    }
    fclose(f);
    qsort(watched, watched_count, sizeof *watched, compare_text);
}

JNIEXPORT jint JNICALL Agent_OnLoad(JavaVM *vm, char *options, void *reserved) {
    (void)reserved;
    if ((*vm)->GetEnv(vm, (void **)&ti, JVMTI_VERSION_11) != JNI_OK || !options) return JNI_ERR;
    option(options, "out=", out_path, sizeof out_path);
    option(options, "watch=", watch_path, sizeof watch_path);
    option(options, "init=", init_marker, sizeof init_marker);
    option(options, "loop=", loop_marker, sizeof loop_marker);
    read_watched();
    stubs = mmap(NULL, stubs_size, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (stubs == MAP_FAILED) return JNI_ERR;
    (*ti)->CreateRawMonitor(ti, "mmt-methods", &lock);
    (*ti)->CreateRawMonitor(ti, "mmt-dump", &dumping);
    jvmtiCapabilities caps = {0};
    caps.can_generate_native_method_bind_events = 1;
    caps.can_generate_breakpoint_events = 1;
    if ((*ti)->AddCapabilities(ti, &caps) != JVMTI_ERROR_NONE) return JNI_ERR;
    jvmtiEventCallbacks calls = {0};
    calls.NativeMethodBind = bound;
    calls.ClassPrepare = prepared;
    calls.Breakpoint = breakpoint;
    calls.VMInit = started;
    calls.VMDeath = death;
    (*ti)->SetEventCallbacks(ti, &calls, sizeof calls);
    (*ti)->SetEventNotificationMode(ti, JVMTI_ENABLE, JVMTI_EVENT_NATIVE_METHOD_BIND, NULL);
    (*ti)->SetEventNotificationMode(ti, JVMTI_ENABLE, JVMTI_EVENT_BREAKPOINT, NULL);
    (*ti)->SetEventNotificationMode(ti, JVMTI_ENABLE, JVMTI_EVENT_VM_INIT, NULL);
    (*ti)->SetEventNotificationMode(ti, JVMTI_ENABLE, JVMTI_EVENT_VM_DEATH, NULL);
    return JNI_OK;
}
