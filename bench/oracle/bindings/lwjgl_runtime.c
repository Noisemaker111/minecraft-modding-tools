/* The fixed part of the generated LWJGL bindings: lookup, symbol resolution, the call, and real off-heap memory.
 * gen-bindings splices its thunks and table in at the marker. */
#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <windows.h>
#define mmt_dlopen(name) ((void *)LoadLibraryA(name))
#define mmt_dlsym(handle, name) ((void *)GetProcAddress((HMODULE)(handle), name))
/* Windows has no process-wide lookup: libraries have to be added. */
#define mmt_dlsym_any(name) ((void *)0)
#define MMT_GL_PROC "wglGetProcAddress"
#else
#include <dlfcn.h>
#define mmt_dlopen(name) dlopen(name, RTLD_NOW | RTLD_GLOBAL)
#define mmt_dlsym(handle, name) dlsym(handle, name)
#define mmt_dlsym_any(name) dlsym(RTLD_DEFAULT, name)
#define MMT_GL_PROC "glXGetProcAddressARB"
#endif

typedef struct {
    const char *key, *symbol;
    uint16_t shape;
    uint8_t kind; /* 1 gl, 2 jni, 3 fnptr, 4 dyncall, 5 needs a real JNIEnv, 6 needs one for its arrays only */
    uint64_t pointers;
} Binding;

static inline float mmt_float(uint64_t v) { float f; uint32_t u = (uint32_t)v; memcpy(&f, &u, 4); return f; }
static inline double mmt_double(uint64_t v) { double d; memcpy(&d, &v, 8); return d; }
static inline uint64_t mmt_float_bits(float f) { uint32_t u; memcpy(&u, &f, 4); return u; }
static inline uint64_t mmt_double_bits(double d) { uint64_t u; memcpy(&u, &d, 8); return u; }

/* The JNIEnv JNI thunks receive. Null until a runtime that implements the array functions installs one. */
void *mmt_env;

/* @generated-tables */

static void *libraries[64];
static unsigned library_count;
static void *addresses[BINDINGS];
static int32_t failed;

static const Binding *at(uint32_t id) { return id && id <= BINDINGS ? &table[id - 1] : 0; }

/* 1-based id of `owner.name(desc)`, 0 when LWJGL has no such method. */
uint32_t mmt_find(const char *key, size_t len) {
    uint32_t lo = 0, hi = BINDINGS;
    while (lo < hi) {
        uint32_t mid = lo + (hi - lo) / 2;
        const char *k = table[mid].key;
        int c = strncmp(k, key, len);
        if (!c && k[len]) c = 1;
        if (!c) return mid + 1;
        if (c < 0) lo = mid + 1; else hi = mid;
    }
    return 0;
}

uint32_t mmt_count(void) { return BINDINGS; }
uint32_t mmt_kind(uint32_t id) { const Binding *b = at(id); return b ? b->kind : 0; }
uint32_t mmt_arity(uint32_t id) { const Binding *b = at(id); return b ? arity[b->shape] : 0; }
/* Which parameters LWJGL passes off-heap addresses in, one bit each. */
uint64_t mmt_pointers(uint32_t id) { const Binding *b = at(id); return b ? b->pointers : 0; }

static size_t copy_out(const char *s, uint8_t *out, size_t cap) {
    size_t n = s ? strlen(s) : 0;
    if (n > cap) n = cap;
    if (n) memcpy(out, s, n);
    return n;
}

uint64_t mmt_key(uint32_t id, uint8_t *out, size_t cap) { const Binding *b = at(id); return copy_out(b ? b->key : 0, out, cap); }

int32_t mmt_add_library(const uint8_t *path, size_t len) {
    char name[4096];
    if (len >= sizeof name || library_count >= 64) return -1;
    memcpy(name, path, len);
    name[len] = 0;
    void *handle = mmt_dlopen(name);
    if (!handle) return -1;
    libraries[library_count++] = handle;
    return 0;
}

/* The added libraries, then anything already loaded into the process (LWJGL dlopens libGL itself). */
static void *loaded_symbol(const char *name) {
    for (unsigned i = 0; i < library_count; i++) {
        void *p = mmt_dlsym(libraries[i], name);
        if (p) return p;
    }
    return mmt_dlsym_any(name);
}

static void *find_symbol(const char *name) {
    void *p = loaded_symbol(name);
    if (p) return p;
    if (name[0] == 'g' && name[1] == 'l' && name[2] != 'f') {
        /* GL entry points the library does not export come from the driver, once a context is current. */
        static void *(*proc)(const char *);
        if (!proc) *(void **)&proc = loaded_symbol(MMT_GL_PROC);
        if (proc) return proc(name);
    }
    return 0;
}

uint64_t mmt_proc(const uint8_t *name, size_t len) {
    char symbol[1024];
    if (len >= sizeof symbol) return 0;
    memcpy(symbol, name, len);
    symbol[len] = 0;
    return (uint64_t)(uintptr_t)find_symbol(symbol);
}

uint64_t mmt_resolve(uint32_t id) {
    const Binding *b = at(id);
    if (!b || !b->symbol[0] || b->kind == 5) return 0;
    if (!addresses[id - 1]) addresses[id - 1] = find_symbol(b->symbol);
    return (uint64_t)(uintptr_t)addresses[id - 1];
}

int32_t mmt_failed(void) { return failed; }

/* `args` are the Java arguments, one slot each (floats and doubles as their bits). A dyncall's last argument is the
 * function address, as in org.lwjgl.system.JNI. A nonzero `fn` overrides the lookup by name. */
uint64_t mmt_call(uint32_t id, uint64_t fn, const uint64_t *args, size_t n) {
    const Binding *b = at(id);
    failed = 1;
    if (!b || b->kind == 5 || (b->kind == 6 && !mmt_env)) return 0;
    if (b->kind == 4) {
        if (n != (size_t)arity[b->shape] + 1) return 0;
        fn = args[n - 1];
    } else {
        if (n != arity[b->shape]) return 0;
        if (!fn) fn = mmt_resolve(id);
    }
    if (!fn) return 0;
    failed = 0;
    return shapes[b->shape]((void *)(uintptr_t)fn, args);
}

/* Off-heap memory is real memory, so the addresses a runtime hands to LWJGL are the ones C reads. */
uint64_t mmt_alloc(uint64_t size) { return (uint64_t)(uintptr_t)calloc(1, size ? size : 1); }
void mmt_free(uint64_t address) { free((void *)(uintptr_t)address); }
void mmt_write(uint64_t address, const uint8_t *from, size_t len) { if (len) memcpy((void *)(uintptr_t)address, from, len); }
void mmt_read(uint64_t address, uint8_t *to, size_t len) { if (len) memcpy(to, (const void *)(uintptr_t)address, len); }
uint32_t mmt_peek32(uint64_t address) { uint32_t v; memcpy(&v, (const void *)(uintptr_t)address, 4); return v; }
uint64_t mmt_cstring(uint64_t address, uint8_t *out, size_t cap) { return copy_out((const char *)(uintptr_t)address, out, cap); }
