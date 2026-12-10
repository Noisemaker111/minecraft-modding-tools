import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/** What a mod's jar holds as a file: its entries, the jars nested in it, its signatures, and which of them use the game. */
final class JarEntries {

    @FunctionalInterface
    interface IntRange {
        void run(int lo, int hi);
    }

    @FunctionalInterface
    interface IOIntTask {
        void run(int index) throws IOException;
    }

    /** Executes [0, count) tasks in parallel on pool, rethrowing the first IOException if any task fails. */
    static void runTasks(java.util.concurrent.ForkJoinPool pool, int count, IOIntTask body) throws IOException {
        IOException[] ioErr = new IOException[1];
        List<java.util.concurrent.ForkJoinTask<?>> tasks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final int idx = i;
            tasks.add(java.util.concurrent.ForkJoinTask.adapt(() -> {
                try {
                    body.run(idx);
                } catch (IOException ex) {
                    synchronized (ioErr) {
                        if (ioErr[0] == null) {
                            ioErr[0] = ex;
                        }
                    }
                }
            }));
        }
        if (java.util.concurrent.ForkJoinTask.inForkJoinPool()) {
            java.util.concurrent.ForkJoinTask.invokeAll(tasks);
        } else {
            pool.submit(() -> java.util.concurrent.ForkJoinTask.invokeAll(tasks)).join();
        }
        if (ioErr[0] != null) {
            throw ioErr[0];
        }
    }

    /** Executes [0, n) in ForkJoin work-stealing chunks when pool is active; falls back to a direct range call otherwise. */
    static void runChunks(java.util.concurrent.ForkJoinPool pool, int n, int chunkSize, IntRange body) {
        int chunks = (n + chunkSize - 1) / chunkSize;
        if (pool == null || chunks <= 1) {
            body.run(0, n);
            return;
        }
        List<java.util.concurrent.ForkJoinTask<?>> tasks = new ArrayList<>(chunks);
        for (int lo = 0; lo < n; lo += chunkSize) {
            int start = lo;
            int end = Math.min(n, lo + chunkSize);
            tasks.add(java.util.concurrent.ForkJoinTask.adapt(() -> body.run(start, end)));
        }
        java.util.concurrent.ForkJoinTask.invokeAll(tasks);
    }

    /** Parsed constant-pool UTF-8 spans (and optional CONSTANT_Class name-index table) backed by a thread-local scratch buffer. */
    static final class ConstantPool {
        int[] utfOff = new int[512];
        int[] utfLen = new int[512];
        int[] clsRef = new int[256];
        int cpCount;
        int clsCount;
        int endPos;

        int[] utfOff() {
            return utfOff;
        }

        int[] utfLen() {
            return utfLen;
        }

        int[] clsRef() {
            return clsRef;
        }

        int cpCount() {
            return cpCount;
        }

        int clsCount() {
            return clsCount;
        }
    }

    private static final ThreadLocal<ConstantPool> CP_SCRATCH = ThreadLocal.withInitial(ConstantPool::new);

    /** Parses a class file's constant pool into a reusable thread-local ConstantPool (callers must not retain across calls). */
    static ConstantPool parseConstantPool(byte[] b, boolean withClasses) {
        if (b == null || b.length < 10 || b[0] != (byte) 0xCA || b[1] != (byte) 0xFE || b[2] != (byte) 0xBA || b[3] != (byte) 0xBE) {
            return null;
        }
        int cpCount = ((b[8] & 0xFF) << 8) | (b[9] & 0xFF);
        ConstantPool cp = CP_SCRATCH.get();
        if (cp.utfOff.length < cpCount) {
            int cap = Math.max(cpCount, cp.utfOff.length * 2);
            cp.utfOff = new int[cap];
            cp.utfLen = new int[cap];
        }
        if (withClasses && cp.clsRef.length < cpCount) {
            cp.clsRef = new int[Math.max(cpCount, cp.clsRef.length * 2)];
        }
        int[] utfOff = cp.utfOff;
        int[] utfLen = cp.utfLen;
        int[] clsRef = withClasses ? cp.clsRef : null;
        Arrays.fill(utfOff, 0, cpCount, 0);
        Arrays.fill(utfLen, 0, cpCount, 0);
        int clsCount = 0;
        int pos = 10;
        int end = b.length;
        for (int i = 1; i < cpCount; i++) {
            if (pos >= end) {
                return null;
            }
            int tag = b[pos++] & 0xFF;
            switch (tag) {
                case 1 -> { // CONSTANT_Utf8
                    if (pos + 2 > end) {
                        return null;
                    }
                    int len = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                    pos += 2;
                    if (pos + len > end) {
                        return null;
                    }
                    utfOff[i] = pos;
                    utfLen[i] = len;
                    pos += len;
                }
                case 7 -> { // CONSTANT_Class
                    if (pos + 2 > end) {
                        return null;
                    }
                    if (clsRef != null) {
                        clsRef[clsCount++] = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                    }
                    pos += 2;
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> pos += 4;
                case 5, 6 -> {
                    pos += 8;
                    i++; // long and double occupy two constant-pool slots
                }
                case 8, 16, 19, 20 -> pos += 2;
                case 15 -> pos += 3;
                default -> {
                    return null;
                }
            }
        }
        cp.cpCount = cpCount;
        cp.clsCount = clsCount;
        cp.endPos = pos;
        return cp;
    }

    /** Fast internal class name reader directly from classfile header; falls back to ASM ClassReader on unusual inputs. */
    static String readClassName(byte[] b) {
        ConstantPool cp = parseConstantPool(b, false);
        if (cp != null && cp.endPos + 4 <= b.length) {
            int thisCls = ((b[cp.endPos + 2] & 0xFF) << 8) | (b[cp.endPos + 3] & 0xFF);
            // Locate CONSTANT_Class #thisCls name index via quick scan of b if needed; fallback to ClassReader only on miss.
            int pos = 10;
            for (int i = 1; i < cp.cpCount && pos < cp.endPos; i++) {
                int tag = b[pos++] & 0xFF;
                if (i == thisCls && tag == 7 && pos + 2 <= cp.endPos) {
                    int nameIdx = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                    if (nameIdx > 0 && nameIdx < cp.cpCount && cp.utfOff[nameIdx] != 0) {
                        return new String(b, cp.utfOff[nameIdx], cp.utfLen[nameIdx], StandardCharsets.UTF_8);
                    }
                    break;
                }
                switch (tag) {
                    case 1 -> pos += 2 + (((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF));
                    case 7, 8, 16, 19, 20 -> pos += 2;
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> pos += 4;
                    case 5, 6 -> {
                        pos += 8;
                        i++;
                    }
                    case 15 -> pos += 3;
                    default -> {
                        return new ClassReader(b).getClassName();
                    }
                }
            }
        }
        return new ClassReader(b).getClassName();
    }

    private static boolean isSkippableStdPrefix(byte[] b, int off, int len, boolean skipJava) {
        if (skipJava && len >= 5 && b[off] == 'j' && b[off + 1] == 'a' && b[off + 2] == 'v' && b[off + 3] == 'a'
            && (b[off + 4] == '/' || (len >= 6 && b[off + 4] == 'x' && b[off + 5] == '/'))) {
            return true;
        }
        return len >= 7 && b[off] == 'k' && b[off + 1] == 'o' && b[off + 2] == 't' && b[off + 3] == 'l'
            && b[off + 4] == 'i' && b[off + 5] == 'n' && (b[off + 6] == '/' || b[off + 6] == 'x');
    }

    static String cachedUtf(byte[] b, int[] off, int[] len, String[] cache, int idx) {
        String s = cache[idx];
        if (s == null) {
            s = new String(b, off[idx], len[idx], StandardCharsets.UTF_8);
            cache[idx] = s;
        }
        return s;
    }

    @FunctionalInterface
    private interface SliceMatcher {
        boolean test(byte[] b, int off, int len);
    }

    private static boolean utfDescriptorsMatch(byte[] b, int[] utfOff, int[] utfLen, int cpCount, boolean skipJava, int minLen, int maxLen, SliceMatcher match) {
        int minUtfLen = Math.max(4, minLen + 2);
        for (int i = 1; i < cpCount; i++) {
            int len = utfLen[i];
            if (len < minUtfLen) {
                continue;
            }
            int off = utfOff[i];
            // Every JVM field/method descriptor and generic signature starts with '(', 'L', '[', '<', or 'T'.
            // Skipping all other UTF-8 constants bypasses class names (already checked in clsRef), method/field names,
            // attribute names, and Kotlin @Metadata / string constants.
            byte first = b[off];
            if (first != '(' && first != 'L' && first != '[' && first != '<' && first != 'T') {
                continue;
            }
            int lim = off + len;
            for (int p = off; p < lim; p++) {
                if (b[p] == 'L') {
                    int start = p + 1;
                    // Fast-skip common Ljava/...; / Ljavax/...; descriptors when java/ is not in the match set.
                    if (skipJava && start + 5 < lim && b[start] == 'j' && b[start + 1] == 'a' && b[start + 2] == 'v' && b[start + 3] == 'a'
                        && (b[start + 4] == '/' || (b[start + 4] == 'x' && b[start + 5] == '/'))) {
                        int q = start + 5;
                        while (q < lim && b[q] != ';' && b[q] != '<') {
                            q++;
                        }
                        if (q < lim) {
                            p = q;
                        }
                        continue;
                    }
                    int q = start;
                    boolean hasSlash = false;
                    while (q < lim) {
                        byte c = b[q];
                        if (c == ';' || c == '<') {
                            break;
                        }
                        if (c == '/') {
                            hasSlash = true;
                        } else if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '$')) {
                            hasSlash = false;
                            break;
                        }
                        q++;
                    }
                    if (q < lim && (b[q] == ';' || b[q] == '<') && q > start && (hasSlash || p == off || b[p - 1] == '(' || b[p - 1] == ')' || b[p - 1] == ';' || b[p - 1] == '[')) {
                        int clen = q - start;
                        if (clen >= minLen && clen <= maxLen && !isSkippableStdPrefix(b, start, clen, skipJava) && match.test(b, start, clen)) {
                            return true;
                        }
                        p = q;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Scans a class file's constant pool (CONSTANT_Class entries and L...; type names inside CONSTANT_Utf8 descriptors/
     * signatures) and returns true if any referenced internal class name satisfies match. Returns true conservatively
     * on truncated or unknown constant-pool structures so callers never skip a class unsafely.
     */
    static boolean referencesAny(byte[] b, java.util.function.Predicate<String> match) {
        return referencesAny(b, false, match);
    }

    static boolean referencesAny(byte[] b, boolean skipJava, java.util.function.Predicate<String> match) {
        ConstantPool cp = parseConstantPool(b, true);
        if (cp == null) {
            return true;
        }
        int[] utfOff = cp.utfOff(), utfLen = cp.utfLen(), clsRef = cp.clsRef();
        int cpCount = cp.cpCount(), clsCount = cp.clsCount();
        // Check CONSTANT_Class entries first (cheapest and most direct hit).
        for (int k = 0; k < clsCount; k++) {
            int idx = clsRef[k];
            if (idx <= 0 || idx >= cpCount || utfOff[idx] == 0) {
                continue;
            }
            int off = utfOff[idx];
            int len = utfLen[idx];
            if (isSkippableStdPrefix(b, off, len, skipJava)) {
                continue;
            }
            String s = new String(b, off, len, StandardCharsets.UTF_8);
            if (s.startsWith("[")) {
                int l = s.indexOf('L');
                if (l >= 0 && s.endsWith(";")) {
                    if (match.test(s.substring(l + 1, s.length() - 1))) {
                        return true;
                    }
                }
            } else if (match.test(s)) {
                return true;
            }
        }
        return utfDescriptorsMatch(b, utfOff, utfLen, cpCount, skipJava, 1, Integer.MAX_VALUE,
            (arr, off, len) -> match.test(new String(arr, off, len, StandardCharsets.ISO_8859_1)));
    }

    /**
     * Zero-allocation open-addressed hash set of UTF-8 byte slices for fast constant-pool and raw-JSON lookups
     * without allocating temporary Strings on non-matching descriptors or ids.
     */
    static final class ByteNameSet {
        static final ByteNameSet EMPTY = new ByteNameSet(List.of());

        final byte[][] table;
        final int mask;
        final int minLen;
        final int maxLen;
        final boolean hasJava;
        final boolean empty;

        ByteNameSet(Collection<String> names) {
            if (names == null || names.isEmpty()) {
                this.table = null;
                this.mask = 0;
                this.minLen = Integer.MAX_VALUE;
                this.maxLen = 0;
                this.hasJava = false;
                this.empty = true;
                return;
            }
            int cap = 16;
            int need = names.size() * 2 + 1;
            while (cap < need) {
                cap <<= 1;
            }
            byte[][] tbl = new byte[cap][];
            int m = cap - 1;
            int lo = Integer.MAX_VALUE;
            int hi = 0;
            boolean java = false;
            for (String s : names) {
                if (s == null || s.isEmpty()) {
                    continue;
                }
                if (!java && (s.startsWith("java/") || s.startsWith("javax/"))) {
                    java = true;
                }
                byte[] k = s.getBytes(StandardCharsets.UTF_8);
                int len = k.length;
                if (len < lo) {
                    lo = len;
                }
                if (len > hi) {
                    hi = len;
                }
                int slot = hashBytes(k, 0, len) & m;
                while (tbl[slot] != null) {
                    if (tbl[slot].length == len && Arrays.equals(tbl[slot], k)) {
                        break;
                    }
                    slot = (slot + 1) & m;
                }
                tbl[slot] = k;
            }
            this.table = tbl;
            this.mask = m;
            this.minLen = lo;
            this.maxLen = hi;
            this.hasJava = java;
            this.empty = hi == 0;
        }

        private static int hashBytes(byte[] b, int off, int len) {
            int h = 0x811c9dc5;
            int lim = off + len;
            for (int i = off; i < lim; i++) {
                h ^= (b[i] & 0xFF);
                h *= 0x01000193;
            }
            h ^= (h >>> 16);
            return h;
        }

        boolean contains(byte[] b, int off, int len) {
            if (empty || len < minLen || len > maxLen) {
                return false;
            }
            int slot = hashBytes(b, off, len) & mask;
            for (;;) {
                byte[] k = table[slot];
                if (k == null) {
                    return false;
                }
                if (k.length == len && Arrays.equals(b, off, off + len, k, 0, len)) {
                    return true;
                }
                slot = (slot + 1) & mask;
            }
        }

        /** True if any CONSTANT_Utf8 entry in class file b equals a key in this set (single CP scan, zero String alloc). */
        boolean containsAnyUtf8(byte[] b) {
            if (empty) {
                return false;
            }
            ConstantPool cp = parseConstantPool(b, false);
            if (cp == null) {
                return true;
            }
            int[] utfOff = cp.utfOff;
            int[] utfLen = cp.utfLen;
            int n = cp.cpCount;
            for (int i = 1; i < n; i++) {
                int len = utfLen[i];
                if (len >= minLen && len <= maxLen && contains(b, utfOff[i], len)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Fast constant-pool check for LambdaMetafactory: returns true only if at least one CONSTANT_InvokeDynamic
     * descriptor in b returns a reference type L<iface>; contained in targetIfaces. Conservative (returns true) on
     * malformed constant pools.
     */
    static boolean invokeDynamicReturnsAny(byte[] b, ByteNameSet targetIfaces) {
        if (targetIfaces == null || targetIfaces.empty) {
            return false;
        }
        if (b == null || b.length < 16 || b[0] != (byte) 0xCA || b[1] != (byte) 0xFE || b[2] != (byte) 0xBA || b[3] != (byte) 0xBE) {
            return true;
        }
        int end = b.length;
        int cpCount = ((b[8] & 0xFF) << 8) | (b[9] & 0xFF);
        int[] utfOff = new int[cpCount];
        int[] utfLen = new int[cpCount];
        int[] natDesc = new int[cpCount];
        int[] indyNat = null;
        int indyCount = 0;
        int pos = 10;
        for (int i = 1; i < cpCount; i++) {
            if (pos >= end) {
                return true;
            }
            int tag = b[pos++] & 0xFF;
            switch (tag) {
                case 1 -> {
                    if (pos + 2 > end) {
                        return true;
                    }
                    int len = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
                    pos += 2;
                    if (pos + len > end) {
                        return true;
                    }
                    utfOff[i] = pos;
                    utfLen[i] = len;
                    pos += len;
                }
                case 12 -> {
                    if (pos + 4 > end) {
                        return true;
                    }
                    natDesc[i] = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
                    pos += 4;
                }
                case 18 -> {
                    if (pos + 4 > end) {
                        return true;
                    }
                    int natIdx = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
                    pos += 4;
                    if (indyNat == null) {
                        indyNat = new int[Math.min(cpCount, 32)];
                    } else if (indyCount == indyNat.length) {
                        indyNat = Arrays.copyOf(indyNat, indyNat.length * 2);
                    }
                    indyNat[indyCount++] = natIdx;
                }
                case 3, 4, 9, 10, 11, 17 -> pos += 4;
                case 5, 6 -> {
                    pos += 8;
                    i++;
                }
                case 7, 8, 16, 19, 20 -> pos += 2;
                case 15 -> pos += 3;
                default -> {
                    return true;
                }
            }
        }
        for (int k = 0; k < indyCount; k++) {
            int natIdx = indyNat[k];
            if (natIdx <= 0 || natIdx >= cpCount) {
                continue;
            }
            int dIdx = natDesc[natIdx];
            if (dIdx <= 0 || dIdx >= cpCount || utfOff[dIdx] == 0) {
                continue;
            }
            int off = utfOff[dIdx];
            int len = utfLen[dIdx];
            int lim = off + len;
            if (len < 4 || b[lim - 1] != ';') {
                continue;
            }
            int rp = lim - 2;
            while (rp >= off && b[rp] != ')') {
                rp--;
            }
            if (rp >= off && rp + 2 < lim - 1 && b[rp + 1] == 'L') {
                int start = rp + 2;
                int clen = (lim - 1) - start;
                if (targetIfaces.contains(b, start, clen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Zero-allocation constant-pool type scan against one or two ByteNameSets. */
    static boolean referencesAny(byte[] b, ByteNameSet first, ByteNameSet second) {
        if ((first == null || first.empty) && (second == null || second.empty)) {
            return false;
        }
        ConstantPool cp = parseConstantPool(b, true);
        if (cp == null) {
            return true;
        }
        boolean skipJava = (first == null || !first.hasJava) && (second == null || !second.hasJava);
        int[] utfOff = cp.utfOff, utfLen = cp.utfLen, clsRef = cp.clsRef;
        int cpCount = cp.cpCount, clsCount = cp.clsCount;
        for (int k = 0; k < clsCount; k++) {
            int idx = clsRef[k];
            if (idx <= 0 || idx >= cpCount || utfOff[idx] == 0) {
                continue;
            }
            int off = utfOff[idx];
            int len = utfLen[idx];
            if (len > 0 && b[off] == '[') {
                int p = off + 1;
                int lim = off + len;
                while (p < lim && b[p] == '[') {
                    p++;
                }
                if (p + 2 < lim && b[p] == 'L' && b[lim - 1] == ';') {
                    off = p + 1;
                    len = lim - 1 - off;
                } else {
                    continue;
                }
            }
            if (isSkippableStdPrefix(b, off, len, skipJava)) {
                continue;
            }
            if ((first != null && first.contains(b, off, len)) || (second != null && second.contains(b, off, len))) {
                return true;
            }
        }
        int minLen = Math.min(first == null ? Integer.MAX_VALUE : first.minLen, second == null ? Integer.MAX_VALUE : second.minLen);
        int maxLen = Math.max(first == null ? 0 : first.maxLen, second == null ? 0 : second.maxLen);
        return utfDescriptorsMatch(b, utfOff, utfLen, cpCount, skipJava, minLen, maxLen,
            (arr, off, len) -> (first != null && first.contains(arr, off, len)) || (second != null && second.contains(arr, off, len)));
    }

    /** Reads a ZipFile entry into an exact-sized byte[] when its uncompressed size is known, avoiding readAllBytes() buffer copies. */
    static byte[] readSizedEntry(ZipFile zf, ZipEntry e) throws IOException {
        long sz = e.getSize();
        try (InputStream in = zf.getInputStream(e)) {
            if (sz >= 0 && sz <= Integer.MAX_VALUE) {
                byte[] buf = new byte[(int) sz];
                int got = in.readNBytes(buf, 0, (int) sz);
                return got == buf.length ? buf : Arrays.copyOf(buf, got);
            }
            return in.readAllBytes();
        }
    }

    /** Methods (class.name+desc) a class declares twice, which the JVM refuses to load it for (ClassFormatError). */
    static List<String> declaredTwice(byte[] bytes) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        ClassReader r = new ClassReader(bytes);
        r.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                if (!seen.add(name + desc)) {
                    out.add(Exposure.dotted(r.getClassName()) + "." + name + desc);
                }
                return null;
            }
        }, ClassReader.SKIP_CODE);
        return out;
    }

    /** Precomputed Boyer-Moore-Horspool needle for zero-allocation, full-skip byte scanning. */
    static final class Needle {
        final byte[] mark;
        final int[] skip = new int[256];

        Needle(String ascii) {
            this(ascii.getBytes(StandardCharsets.ISO_8859_1));
        }

        Needle(byte[] mark) {
            this.mark = mark;
            int m = mark.length;
            Arrays.fill(skip, Math.max(1, m));
            for (int j = 0; j < m - 1; j++) {
                skip[mark[j] & 0xFF] = m - 1 - j;
            }
        }

        int indexIn(byte[] data) {
            return indexIn(data, 0);
        }

        int indexIn(byte[] data, int from) {
            return bmhSearch(data, mark, skip, from, data.length);
        }

        int indexIn(byte[] data, int from, int end) {
            return bmhSearch(data, mark, skip, from, end);
        }
    }

    private static final ThreadLocal<int[]> BMH_SKIP = ThreadLocal.withInitial(() -> new int[256]);

    private static int bmhSearch(byte[] data, byte[] mark, int[] skip, int from) {
        return bmhSearch(data, mark, skip, from, data.length);
    }

    private static int bmhSearch(byte[] data, byte[] mark, int[] skip, int from, int end) {
        int m = mark.length;
        if (m == 0) {
            return from;
        }
        int last = m - 1;
        byte lastByte = mark[last];
        for (int i = from, limit = end - m; i <= limit; ) {
            byte b = data[i + last];
            if (b == lastByte) {
                int j = last - 1;
                while (j >= 0 && data[i + j] == mark[j]) {
                    j--;
                }
                if (j < 0) {
                    return i;
                }
            }
            i += skip[b & 0xFF];
        }
        return -1;
    }

    /** Where mark first is in data, or -1 (zero-allocation thread-local Boyer-Moore-Horspool). */
    static int indexOf(byte[] data, byte[] mark) {
        return indexOf(data, mark, 0);
    }

    static int indexOf(byte[] data, byte[] mark, int from) {
        int m = mark.length;
        if (m == 0) {
            return from;
        }
        if (from > data.length - m) {
            return -1;
        }
        int[] skip = BMH_SKIP.get();
        Arrays.fill(skip, m);
        for (int j = 0; j < m - 1; j++) {
            skip[mark[j] & 0xFF] = m - 1 - j;
        }
        return bmhSearch(data, mark, skip, from);
    }

    /** Reads one ZipInputStream entry directly into baos without allocating a copy. */
    private static void readZipInto(ZipInputStream zip, ExposeBaos baos, byte[] buf) throws IOException {
        baos.reset();
        int r;
        while ((r = zip.read(buf)) >= 0) {
            baos.write(buf, 0, r);
        }
    }

    /** Reads one ZipInputStream entry using a reusable scratch buffer to avoid ZipInputStream.readAllBytes()'s per-entry 8 KB buffer allocation. */
    static byte[] readZipEntry(ZipInputStream zip, ByteArrayOutputStream baos, byte[] buf) throws IOException {
        baos.reset();
        int r;
        while ((r = zip.read(buf)) >= 0) {
            baos.write(buf, 0, r);
        }
        return baos.toByteArray();
    }

    /** Reads one ZipInputStream entry, avoiding double-copy via baos when the entry's uncompressed size is known. */
    static byte[] readZipEntrySized(ZipInputStream zip, ZipEntry e, ByteArrayOutputStream baos, byte[] buf) throws IOException {
        long sz = e.getSize();
        if (sz > 0 && sz <= 16_777_216L) {
            byte[] out = new byte[(int) sz];
            int off = 0;
            while (off < out.length) {
                int r = zip.read(out, off, out.length - off);
                if (r < 0) {
                    return Arrays.copyOf(out, off);
                }
                off += r;
            }
            int extra = zip.read();
            if (extra < 0) {
                return out;
            }
            baos.reset();
            baos.write(out);
            baos.write(extra);
            int r;
            while ((r = zip.read(buf)) >= 0) {
                baos.write(buf, 0, r);
            }
            return baos.toByteArray();
        }
        return readZipEntry(zip, baos, buf);
    }

    /**
     * A jar's files by name (directories left out); times gets each file's time, and each directory's. An entry pointing
     * outside the jar refuses it.
     */
    static Map<String, byte[]> entries(byte[] jar, String name, Map<String, Long> times) throws IOException {
        return readEntries(jar, name, times, false);
    }

    /** Reads only classes, nested jars, and loader metadata from an in-memory jar (skips inflating assets/resources). */
    static Map<String, byte[]> entriesCodeAndMeta(byte[] jar, String name) throws IOException {
        return readEntries(jar, name, null, true);
    }

    private static Map<String, byte[]> readEntries(byte[] jar, String name, Map<String, Long> times, boolean codeAndMetaOnly) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
        byte[] buf = new byte[16384];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String n = e.getName();
                if (unsafe(n)) {
                    throw new IOException(name + " has an entry that points outside the jar: " + n);
                }
                if (!e.isDirectory() && (!codeAndMetaOnly || n.endsWith(".class") || n.endsWith(".jar") || n.equals("fabric.mod.json")
                    || n.equals("META-INF/jarjar/metadata.json") || n.equals("META-INF/mods.toml") || n.equals("META-INF/neoforge.mods.toml"))) {
                    entries.put(n, readZipEntrySized(zip, e, baos, buf));
                }
                if (times != null) {
                    times.put(n, e.getTime());
                }
            }
        }
        return entries;
    }

    /**
     * Jar-in-jar: nested jars are where META-INF/jarjar/metadata.json says ("path", often META-INF/jars/), in
     * META-INF/jarjar/, where fabric.mod.json lists them ("jars": [{"file": ...}]), and every other jar inside whose classes
     * use the game (selfLoaded). Every reader of a mod's code (ModNames, the hand-back, the port) reads this one set.
     */
    static Set<String> nested(Map<String, byte[]> entries) {
        Set<String> nested = listed(entries);
        nested.addAll(selfLoaded(entries, nested));
        return nested;
    }

    /**
     * The jars inside a jar that no loader metadata lists and whose classes use the game: code the mod's own classes put on
     * the class path at start (a mod locator, a language adapter, a loader of its own that unpacks it), which runs in the
     * game as surely as a listed jar. A jar whose classes only name the game in text (a crash-log reader's patterns) is no
     * game code.
     */
    static Set<String> selfLoaded(Map<String, byte[]> entries, Set<String> listed) {
        Set<String> out = new TreeSet<>();
        for (var e : entries.entrySet()) {
            if (e.getKey().endsWith(".jar") && !listed.contains(e.getKey()) && usesGame(e.getValue())) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    static final byte[] GAME_PACKAGE = "net/minecraft/".getBytes(StandardCharsets.ISO_8859_1), BLAZE3D_PACKAGE = "com/mojang/blaze3d/".getBytes(StandardCharsets.ISO_8859_1);
    static final Needle GAME_NEEDLE = new Needle(GAME_PACKAGE), BLAZE3D_NEEDLE = new Needle(BLAZE3D_PACKAGE);
    static final Map<byte[], Boolean> USES_GAME = Collections.synchronizedMap(new WeakHashMap<>());

    /** Whether a jar's classes, or those of the jars inside it, refer to a class of the game (its class constants). */
    static boolean usesGame(byte[] jar) {
        Boolean known = USES_GAME.get(jar);
        if (known != null) {
            return known;
        }
        boolean uses = false;
        ExposeBaos baos = new ExposeBaos(8192);
        byte[] buf = new byte[16384];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; !uses && (e = zip.getNextEntry()) != null; ) {
                if (e.getName().endsWith(".class")) {
                    readZipInto(zip, baos, buf);
                    uses = !gameClasses(baos.rawBuf(), baos.size()).isEmpty();
                } else if (e.getName().endsWith(".jar")) {
                    uses = usesGame(readZipEntrySized(zip, e, baos, buf));
                }
            }
        } catch (IOException notAJar) {
            uses = false;
        }
        USES_GAME.put(jar, uses);
        return uses;
    }

    /**
     * The game classes (net/minecraft/, com/mojang/blaze3d/) a class refers to as types: in its references, descriptors,
     * signatures and annotations, never in its text.
     */
    static Set<String> gameClasses(byte[] bytes) {
        return gameClasses(bytes, bytes.length);
    }

    private static Set<String> gameClasses(byte[] bytes, int len) {
        Set<String> out = new TreeSet<>();
        if (GAME_NEEDLE.indexIn(bytes, 0, len) < 0 && BLAZE3D_NEEDLE.indexIn(bytes, 0, len) < 0) {
            return out; // most library classes: no parse
        }
        try {
            new ClassReader(bytes, 0, len).accept(new ClassRemapper(new ClassVisitor(Opcodes.ASM9) { }, new Remapper(Opcodes.ASM9) {
                @Override
                public String map(String internalName) {
                    if (internalName.startsWith("net/minecraft/") || internalName.startsWith("com/mojang/blaze3d/")) {
                        out.add(internalName);
                    }
                    return internalName;
                }
            }), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (RuntimeException unparsed) {
            // a class the JVM refuses too
        }
        return out;
    }

    /**
     * The first game class a jar's classes name that a release lacks, or null. A jar the mod's own code loads that names
     * game classes its release lacks is not written in that release's names: its own code renames it at start, through a
     * table of its own (one file for every release), so the port leaves it, and the hand-back too, as it came.
     */
    static String notIn(byte[] jar, java.util.function.Predicate<String> release) {
        ExposeBaos baos = new ExposeBaos(8192);
        byte[] buf = new byte[16384];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/versions/")) {
                    readZipInto(zip, baos, buf);
                    for (String c : gameClasses(baos.rawBuf(), baos.size())) {
                        if (!release.test(c)) {
                            return c;
                        }
                    }
                }
            }
        } catch (IOException notAJar) {
            return null;
        }
        return null;
    }

    /** A letter, digit or underscore: what a regular expression's word boundary (\b) tells a word by. */
    static boolean word(char c) {
        return c < 128 && (Character.isLetterOrDigit(c) || c == '_');
    }

    /**
     * A jar that records the digest (MD5, SHA-1 or SHA-256, as hex) of a jar it carries in a text file beside it (a loader
     * of its own checking the jar it unpacks) records the new jar's: the digest of what was ported is no longer that of the
     * jar carried. files: the jar's files, rewritten in place; was and after: its nested jars by name, as they came and as
     * they are written now.
     */
    private static final boolean[] HEX_BYTE = new boolean[256];
    static {
        for (int c = '0'; c <= '9'; c++) {
            HEX_BYTE[c] = true;
        }
        for (int c = 'a'; c <= 'f'; c++) {
            HEX_BYTE[c] = true;
        }
        for (int c = 'A'; c <= 'F'; c++) {
            HEX_BYTE[c] = true;
        }
    }

    static void redigest(Map<String, byte[]> files, Map<String, byte[]> was, Map<String, byte[]> after) {
        redigest(files, was, after, null);
    }

    /** Bitmask of digest hex run lengths (bit 0 = 32 MD5, bit 1 = 40 SHA-1, bit 2 = 64 SHA-256) present in raw. */
    private static int hexRunMask(byte[] raw) {
        int mask = 0;
        int len = raw.length;
        int i = 0;
        while (i < len) {
            if (!HEX_BYTE[raw[i] & 0xFF]) {
                i++;
                continue;
            }
            int start = i;
            while (i < len && HEX_BYTE[raw[i] & 0xFF]) {
                i++;
            }
            int run = i - start;
            if (run == 32) {
                mask |= 1;
            } else if (run == 40) {
                mask |= 2;
            } else if (run == 64) {
                mask |= 4;
            }
            if (mask == 7) {
                return 7;
            }
        }
        return mask;
    }

    private static void digestPair(byte[][] pair, String algorithm, String[] fromHexArr, String[] toHexArr, int j) {
        try {
            var digest = java.security.MessageDigest.getInstance(algorithm);
            fromHexArr[j] = HexFormat.of().formatHex(digest.digest(pair[0]));
            toHexArr[j] = HexFormat.of().formatHex(digest.digest(pair[1]));
        } catch (java.security.NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    static void redigest(Map<String, byte[]> files, Map<String, byte[]> was, Map<String, byte[]> after, java.util.concurrent.ForkJoinPool pool) {
        List<byte[][]> changedJars = null;
        for (var e : after.entrySet()) {
            byte[] before = was.get(e.getKey());
            byte[] now = e.getValue();
            if (before != null && !Arrays.equals(before, now)) {
                if (changedJars == null) {
                    changedJars = new ArrayList<>();
                }
                changedJars.add(new byte[][] { before, now });
            }
        }
        if (changedJars == null) {
            return;
        }
        List<Map.Entry<String, byte[]>> candidates = new ArrayList<>();
        for (var e : files.entrySet()) {
            String n = e.getKey();
            byte[] raw = e.getValue();
            if (!n.endsWith(".class") && !n.endsWith(".jar") && raw.length >= 32 && raw.length <= 1 << 20) {
                candidates.add(e);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        // Scan candidate files FIRST for 32/40/64-char hex runs so we never compute MD5/SHA-1/SHA-256 of large nested
        // jars when no file in the jar even contains a hex digest of that length.
        int cn = candidates.size();
        int[] masks = new int[cn];
        if (pool != null && cn >= 128) {
            runChunks(pool, cn, 64, (lo, hi) -> {
                for (int idx = lo; idx < hi; idx++) {
                    masks[idx] = hexRunMask(candidates.get(idx).getValue());
                }
            });
        } else {
            for (int idx = 0; idx < cn; idx++) {
                masks[idx] = hexRunMask(candidates.get(idx).getValue());
            }
        }
        int neededMask = 0;
        List<Map.Entry<String, byte[]>> targets = new ArrayList<>();
        for (int idx = 0; idx < cn; idx++) {
            if (masks[idx] != 0) {
                neededMask |= masks[idx];
                targets.add(candidates.get(idx));
            }
        }
        if (neededMask == 0) {
            return;
        }
        List<String> algos = new ArrayList<>(3);
        if ((neededMask & 1) != 0) {
            algos.add("MD5");
        }
        if ((neededMask & 2) != 0) {
            algos.add("SHA-1");
        }
        if ((neededMask & 4) != 0) {
            algos.add("SHA-256");
        }
        int jobs = changedJars.size() * algos.size();
        String[] fromHexArr = new String[jobs];
        String[] toHexArr = new String[jobs];
        List<byte[][]> finalChanged = changedJars;
        if (pool != null && jobs >= 2) {
            runChunks(pool, jobs, 1, (lo, hi) -> {
                for (int j = lo; j < hi; j++) {
                    digestPair(finalChanged.get(j / algos.size()), algos.get(j % algos.size()), fromHexArr, toHexArr, j);
                }
            });
        } else {
            for (int j = 0; j < jobs; j++) {
                digestPair(finalChanged.get(j / algos.size()), algos.get(j % algos.size()), fromHexArr, toHexArr, j);
            }
        }
        Map<String, String> moved = new HashMap<>(jobs * 2);
        boolean[] firstHex = new boolean[256];
        for (int j = 0; j < jobs; j++) {
            String fromHex = fromHexArr[j];
            moved.put(fromHex, toHexArr[j]);
            char c0 = fromHex.charAt(0);
            firstHex[c0] = true;
            firstHex[Character.toUpperCase(c0)] = true;
        }
        int n = targets.size();
        if (pool != null && n >= 128) {
            byte[][] updated = new byte[n][];
            runChunks(pool, n, 64, (lo, hi) -> {
                for (int idx = lo; idx < hi; idx++) {
                    updated[idx] = redigestOne(targets.get(idx).getValue(), moved, firstHex);
                }
            });
            for (int idx = 0; idx < n; idx++) {
                if (updated[idx] != null) {
                    targets.get(idx).setValue(updated[idx]);
                }
            }
        } else {
            for (int idx = 0; idx < n; idx++) {
                byte[] rep = redigestOne(targets.get(idx).getValue(), moved, firstHex);
                if (rep != null) {
                    targets.get(idx).setValue(rep);
                }
            }
        }
    }

    private static byte[] redigestOne(byte[] raw, Map<String, String> moved, boolean[] firstHex) {
        // Step-by-32 hex scan: every run of >=32 hex chars covers minStart+31, skipping non-hex regions 32 bytes at a time.
        StringBuilder out = null;
        String text = null;
        int from = 0;
        int minStart = 0;
        int end = raw.length;
        while (minStart + 31 < end) {
            int probe = minStart + 31;
            if (!HEX_BYTE[raw[probe] & 0xFF]) {
                minStart = probe + 1;
                continue;
            }
            int start = probe;
            while (start > minStart && HEX_BYTE[raw[start - 1] & 0xFF]) {
                start--;
            }
            int i = probe + 1;
            while (i < end && HEX_BYTE[raw[i] & 0xFF]) {
                i++;
            }
            int length = i - start;
            if ((length == 32 || length == 40 || length == 64)
                && firstHex[raw[start] & 0xFF]
                && (start == 0 || !word((char) (raw[start - 1] & 0xFF)))
                && (i == end || !word((char) (raw[i] & 0xFF)))) {
                String found = new String(raw, start, length, StandardCharsets.ISO_8859_1);
                String now = moved.get(found.toLowerCase(Locale.ROOT));
                if (now != null) {
                    if (text == null) {
                        text = new String(raw, StandardCharsets.ISO_8859_1);
                        out = new StringBuilder(raw.length);
                    }
                    out.append(text, from, start).append(found.equals(found.toUpperCase(Locale.ROOT)) ? now.toUpperCase(Locale.ROOT) : now);
                    from = i;
                }
            }
            minStart = i + 1;
        }
        return out == null ? null : out.append(text, from, text.length()).toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /** The nested jars a loader reads from its metadata, and META-INF/jarjar/, where NeoForge's loader looks. */
    static Set<String> listed(Map<String, byte[]> entries) {
        Set<String> nested = new HashSet<>();
        byte[] list = entries.get("META-INF/jarjar/metadata.json");
        if (list != null) {
            for (Object j : Json.array(Json.object(Json.parse(new String(list, StandardCharsets.UTF_8))).getOrDefault("jars", List.of()))) {
                nested.add(Json.text(Json.object(j), "path", ""));
            }
        }
        byte[] fmj = entries.get("fabric.mod.json");
        if (fmj != null) {
            try {
                for (Object j : Json.object(Json.parse(new String(fmj, StandardCharsets.UTF_8))).get("jars") instanceof List<?> l ? l : List.of()) {
                    if (j instanceof Map<?, ?> m && m.get("file") instanceof String file) {
                        nested.add(file);
                    }
                }
            } catch (RuntimeException unreadable) {
                // the loader rejects it too
            }
        }
        for (String n : entries.keySet()) {
            if (n.startsWith("META-INF/jarjar/") && n.endsWith(".jar")) {
                nested.add(n);
            }
        }
        nested.retainAll(entries.keySet());
        return nested;
    }

    /**
     * Writes the directory entries of a file's folders that are not written yet (written holds them), before the file, as
     * the jar tool and Gradle write a jar. A mod that finds its own classes by package asks the class loader for the
     * package's folder (ClassLoader.getResources("a/b/"), as org.reflections' forPackage does for YUNG's API's
     * registrations), which a jar without the folder's entry does not have: nothing is found, and nothing registered.
     */
    /**
     * Raw ZIP metadata for an untouched passive entry in the source jar, allowing zero-inflate / zero-deflate raw copy
     * into the ported jar (or directly into SHA-256 on --report-only).
     */
    record RawEntry(String name, int method, int dosTime, int dosDate, long crc, long compSize, long uncompSize, long localOffset) {
    }

    /** Passive untouched entries backed by the source jar file on disk, plus the source's original entry order. */
    record Passive(Path sourceFile, Map<String, RawEntry> entries, List<String> order) {
    }

    private static final Set<String> PASSIVE_BINARY_EXT = Set.of(
        ".png", ".ogg", ".wav", ".mp3", ".flac", ".jpg", ".jpeg", ".webp", ".gif", ".bmp",
        ".ico", ".tga", ".dds", ".ktx", ".so", ".dylib", ".dll", ".ttf", ".otf", ".nbt",
        ".gz", ".xz", ".dat", ".bin", ".bbmodel"
    );

    private static final Set<String> ALREADY_COMPRESSED_EXT = Set.of(
        ".jar", ".zip", ".gz", ".xz", ".png", ".ogg", ".jpg", ".jpeg", ".webp", ".mp3",
        ".flac", ".gif", ".ktx", ".woff2"
    );

    private static String lowerExt(String name) {
        int slash = name.lastIndexOf('/');
        int dot = name.lastIndexOf('.');
        if (dot <= slash || dot < 0) {
            return "";
        }
        return name.substring(dot).toLowerCase(Locale.ROOT);
    }

    /** Whether an entry is strictly untouched by porting (never class/jar/data/metadata/config), safe to keep lazy. */
    static boolean isPassive(String name) {
        if (name.endsWith(".class") || name.endsWith(".jar") || name.endsWith(".accesswidener")
            || name.endsWith(".classtweaker") || name.endsWith(".cfg") || name.endsWith(".toml")
            || name.startsWith("data/") || name.startsWith("META-INF/")
            || name.equals("fabric.mod.json") || name.equals("pack.mcmeta")) {
            return false;
        }
        if (name.startsWith("assets/")) {
            return true;
        }
        return PASSIVE_BINARY_EXT.contains(lowerExt(name));
    }

    /** Whether an entry's payload is already compressed, so storing it (method 0) avoids burning DEFLATE CPU for ~0% gain. */
    static boolean isAlreadyCompressed(String name) {
        return ALREADY_COMPRESSED_EXT.contains(lowerExt(name));
    }

    /**
     * A jar as its active files (in order), its file/folder times, and optional lazy passive entries backed by the
     * source jar on disk. Keeping passive assets (PNG/OGG/asset JSON/native libs — ~60% of corpus bytes) lazy avoids
     * inflating them into heap, copying them between steps, and re-deflating them at write/hash time.
     */
    record Unpacked(Map<String, byte[]> files, Map<String, Long> times, Passive passive) {
        Unpacked(Map<String, byte[]> files, Map<String, Long> times) {
            this(files, times, null);
        }

        static Unpacked of(byte[] jar, String name) throws IOException {
            Map<String, Long> times = new HashMap<>();
            return new Unpacked(entries(jar, name, times), times, null);
        }

        /**
         * Reads a jar from disk via its ZIP central directory: active entries are inflated once into files, while
         * untouched passive entries stay as lightweight RawEntry slices into the source jar. Falls back to eager read
         * on ZIP64 or non-standard archives.
         */
        static Unpacked of(Path jar, String name) throws IOException {
            Unpacked fast = readFast(jar, name);
            if (fast != null) {
                return fast;
            }
            return of(Files.readAllBytes(jar), name);
        }

        /** Files written with these times, keeping only the times of what the jar holds: a folder all of whose files went keeps none. */
        static Unpacked written(Map<String, byte[]> files, Map<String, Long> times) {
            return written(files, times, null);
        }

        static Unpacked written(Map<String, byte[]> files, Map<String, Long> times, Passive passive) {
            Map<String, Long> held = new HashMap<>();
            for (String file : files.keySet()) {
                keepTimes(file, times, held);
            }
            if (passive != null) {
                for (String file : passive.entries().keySet()) {
                    if (!files.containsKey(file)) {
                        keepTimes(file, times, held);
                    }
                }
            }
            return new Unpacked(files, held, passive);
        }

        private static void keepTimes(String file, Map<String, Long> times, Map<String, Long> held) {
            for (int slash = file.indexOf('/'); slash >= 0; slash = file.indexOf('/', slash + 1)) {
                String folder = file.substring(0, slash + 1);
                held.put(folder, times.getOrDefault(folder, 0L));
            }
            held.put(file, times.getOrDefault(file, 0L));
        }

        /** The jar: each file after the folders it is in, which take their times from times, as do the files. */
        byte[] zip(int level) throws IOException {
            return zip(level, null);
        }

        byte[] zip(int level, java.util.concurrent.ForkJoinPool pool) throws IOException {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            zipTo(buffer, level, pool);
            return buffer.toByteArray();
        }

        /** Streams the exact ported jar bytes directly into SHA-256 (zero heap buffer allocation for --report-only). */
        String sha256Hex(int level, long[] byteCount) throws IOException {
            return sha256Hex(level, byteCount, null);
        }

        String sha256Hex(int level, long[] byteCount, java.util.concurrent.ForkJoinPool pool) throws IOException {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                CountingOutputStream counter = new CountingOutputStream(OutputStream.nullOutputStream());
                try (DigestOutputStream digest = new DigestOutputStream(counter, md)) {
                    zipTo(digest, level, pool);
                }
                if (byteCount != null && byteCount.length > 0) {
                    byteCount[0] = counter.count;
                }
                return HexFormat.of().formatHex(md.digest(), 0, 8);
            } catch (java.security.NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        /** Writes the ported jar to dest while computing its exact SHA-256 in a single streaming pass. */
        String writeAndSha256Hex(Path dest, int level, long[] byteCount) throws IOException {
            return writeAndSha256Hex(dest, level, byteCount, null);
        }

        String writeAndSha256Hex(Path dest, int level, long[] byteCount, java.util.concurrent.ForkJoinPool pool) throws IOException {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (
                    OutputStream fileOut = new BufferedOutputStream(Files.newOutputStream(dest), 65536);
                    CountingOutputStream counter = new CountingOutputStream(fileOut);
                    DigestOutputStream digest = new DigestOutputStream(counter, md)
                ) {
                    zipTo(digest, level, pool);
                    digest.flush();
                    if (byteCount != null && byteCount.length > 0) {
                        byteCount[0] = counter.count;
                    }
                }
                return HexFormat.of().formatHex(md.digest(), 0, 8);
            } catch (java.security.NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        /**
         * Writes a deterministic standard ZIP to out. Active entries use STORED for already-compressed files or when
         * level == NO_COMPRESSION, and BEST_SPEED when level == DEFAULT_COMPRESSION. Passive entries copy raw
         * compressed bytes straight from passive.sourceFile without inflating or deflating.
         */
        void zipTo(OutputStream out, int level) throws IOException {
            zipTo(out, level, null);
        }

        void zipTo(OutputStream out, int level, java.util.concurrent.ForkJoinPool pool) throws IOException {
            List<String> emitOrder = orderedEntries();
            // Estimate worst-case entry count (files + folders); fall back to ZipOutputStream if near ZIP32 65535 limit.
            if (emitOrder.size() >= 60000) {
                zipFallback(out, level, emitOrder);
                return;
            }
            int deflateLevel = level == Deflater.DEFAULT_COMPRESSION ? Deflater.BEST_SPEED : level;
            // Pre-deflate active compressible entries in parallel when pool is active to remove serial ZIP write tail on mega-jars.
            Map<String, PreDeflated> pre = null;
            if (pool != null && level != Deflater.NO_COMPRESSION && files.size() >= 128) {
                List<String> toDeflate = new ArrayList<>();
                for (String key : emitOrder) {
                    byte[] active = files.get(key);
                    if (active != null && active.length > 0 && !isAlreadyCompressed(key)) {
                        toDeflate.add(key);
                    }
                }
                if (toDeflate.size() >= 128) {
                    int m = toDeflate.size();
                    PreDeflated[] done = new PreDeflated[m];
                    runChunks(pool, m, 64, (lo, hi) -> {
                        Deflater def = new Deflater(deflateLevel, true);
                        CRC32 crc = new CRC32();
                        byte[] scratch = new byte[16384];
                        ExposeBaos baos = new ExposeBaos(16384);
                        try {
                            for (int i = lo; i < hi; i++) {
                                byte[] data = files.get(toDeflate.get(i));
                                crc.reset();
                                crc.update(data);
                                long crcVal = crc.getValue();
                                def.reset();
                                def.setInput(data);
                                def.finish();
                                baos.reset();
                                while (!def.finished()) {
                                    int n = def.deflate(scratch);
                                    if (n > 0) {
                                        baos.write(scratch, 0, n);
                                    }
                                }
                                done[i] = new PreDeflated(crcVal, baos.toByteArray());
                            }
                        } finally {
                            def.end();
                        }
                    });
                    pre = new HashMap<>(m * 2);
                    for (int i = 0; i < m; i++) {
                        pre.put(toDeflate.get(i), done[i]);
                    }
                }
            }
            FastZipWriter writer = new FastZipWriter(out, deflateLevel);
            FileChannel rawChannel = passive != null && !passive.entries().isEmpty()
                ? FileChannel.open(passive.sourceFile(), StandardOpenOption.READ)
                : null;
            try {
                Set<String> writtenFolders = new HashSet<>();
                byte[] copyBuf = rawChannel != null ? new byte[65536] : null;
                ByteBuffer hdrBuf = rawChannel != null ? ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN) : null;
                for (String key : emitOrder) {
                    writeFolders(writer, writtenFolders, key, times);
                    byte[] active = files.get(key);
                    if (active != null) {
                        long t = times.getOrDefault(key, 0L);
                        PreDeflated pd = pre == null ? null : pre.get(key);
                        if (pd != null) {
                            writer.writePreDeflated(key, active.length, pd.crc(), pd.comp(), t);
                        } else {
                            boolean store = level == Deflater.NO_COMPRESSION || isAlreadyCompressed(key);
                            writer.writeEntry(key, active, t, store);
                        }
                    } else if (passive != null) {
                        RawEntry raw = passive.entries().get(key);
                        if (raw != null) {
                            writer.writeRaw(raw, rawChannel, hdrBuf, copyBuf);
                        }
                    }
                }
                writer.finish();
            } finally {
                writer.close();
                if (rawChannel != null) {
                    rawChannel.close();
                }
            }
        }

        private List<String> orderedEntries() {
            if (passive == null || passive.order().isEmpty()) {
                return new ArrayList<>(files.keySet());
            }
            List<String> out = new ArrayList<>(files.size() + passive.entries().size());
            Set<String> emitted = new HashSet<>(files.size() + passive.entries().size());
            for (String name : passive.order()) {
                if ((files.containsKey(name) || passive.entries().containsKey(name)) && emitted.add(name)) {
                    out.add(name);
                }
            }
            for (String name : files.keySet()) {
                if (emitted.add(name)) {
                    out.add(name);
                }
            }
            return out;
        }

        private void writeFolders(FastZipWriter writer, Set<String> written, String file, Map<String, Long> times) throws IOException {
            for (int slash = file.indexOf('/'); slash >= 0; slash = file.indexOf('/', slash + 1)) {
                String folder = file.substring(0, slash + 1);
                if (written.add(folder)) {
                    writer.writeDir(folder, times.getOrDefault(folder, 0L));
                }
            }
        }

        private void zipFallback(OutputStream out, int level, List<String> emitOrder) throws IOException {
            int deflateLevel = level == Deflater.DEFAULT_COMPRESSION ? Deflater.BEST_SPEED : level;
            ZipFile zf = passive != null && !passive.entries().isEmpty() ? new ZipFile(passive.sourceFile().toFile()) : null;
            try (ZipOutputStream zos = new ZipOutputStream(out)) {
                zos.setLevel(deflateLevel);
                Set<String> folders = new HashSet<>();
                for (String key : emitOrder) {
                    folders(zos, folders, key, times);
                    byte[] data = files.get(key);
                    if (data == null && zf != null) {
                        ZipEntry ze = zf.getEntry(key);
                        if (ze != null) {
                            try (InputStream in = zf.getInputStream(ze)) {
                                data = in.readAllBytes();
                            }
                        }
                    }
                    if (data == null) {
                        continue;
                    }
                    ZipEntry entry = new ZipEntry(key);
                    entry.setTime(times.getOrDefault(key, 0L));
                    if (level == Deflater.NO_COMPRESSION || isAlreadyCompressed(key)) {
                        entry.setMethod(ZipEntry.STORED);
                        entry.setSize(data.length);
                        entry.setCompressedSize(data.length);
                        CRC32 crc = new CRC32();
                        crc.update(data);
                        entry.setCrc(crc.getValue());
                    }
                    zos.putNextEntry(entry);
                    zos.write(data);
                    zos.closeEntry();
                }
            } finally {
                if (zf != null) {
                    zf.close();
                }
            }
        }
    }

    private static Unpacked readFast(Path jar, String name) throws IOException {
        try (FileChannel ch = FileChannel.open(jar, StandardOpenOption.READ)) {
            long fileSize = ch.size();
            if (fileSize < 22 || fileSize >= 0xFFFFFFFFL) {
                return null;
            }
            int tailLen = (int) Math.min(fileSize, 65557L);
            ByteBuffer tail = ByteBuffer.allocate(tailLen).order(ByteOrder.LITTLE_ENDIAN);
            readFully(ch, tail, fileSize - tailLen);
            int eocdPos = -1;
            for (int i = tailLen - 22; i >= 0; i--) {
                if (tail.getInt(i) == 0x06054b50) {
                    int commentLen = tail.getShort(i + 20) & 0xFFFF;
                    if (i + 22 + commentLen == tailLen) {
                        eocdPos = i;
                        break;
                    }
                }
            }
            if (eocdPos < 0) {
                return null;
            }
            int cdCount = tail.getShort(eocdPos + 10) & 0xFFFF;
            long cdSize = tail.getInt(eocdPos + 12) & 0xFFFFFFFFL;
            long cdOffset = tail.getInt(eocdPos + 16) & 0xFFFFFFFFL;
            if (cdCount == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL || cdOffset + cdSize > fileSize) {
                return null;
            }
            ByteBuffer cd = ByteBuffer.allocate((int) cdSize).order(ByteOrder.LITTLE_ENDIAN);
            readFully(ch, cd, cdOffset);
            Map<String, byte[]> files = new LinkedHashMap<>();
            Map<String, Long> times = new HashMap<>();
            Map<String, RawEntry> passive = new LinkedHashMap<>();
            List<String> order = new ArrayList<>(cdCount);
            Inflater inflater = new Inflater(true);
            ByteBuffer lfh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN);
            byte[] infBuf = new byte[16384];
            try {
                int pos = 0;
                for (int i = 0; i < cdCount; i++) {
                    if (pos + 46 > cdSize || cd.getInt(pos) != 0x02014b50) {
                        return null;
                    }
                    int flags = cd.getShort(pos + 8) & 0xFFFF;
                    int method = cd.getShort(pos + 10) & 0xFFFF;
                    int dosTime = cd.getShort(pos + 12) & 0xFFFF;
                    int dosDate = cd.getShort(pos + 14) & 0xFFFF;
                    long crc = cd.getInt(pos + 16) & 0xFFFFFFFFL;
                    long compSize = cd.getInt(pos + 20) & 0xFFFFFFFFL;
                    long uncompSize = cd.getInt(pos + 24) & 0xFFFFFFFFL;
                    int nameLen = cd.getShort(pos + 28) & 0xFFFF;
                    int extraLen = cd.getShort(pos + 30) & 0xFFFF;
                    int commentLen = cd.getShort(pos + 32) & 0xFFFF;
                    long localOffset = cd.getInt(pos + 42) & 0xFFFFFFFFL;
                    if (compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOffset == 0xFFFFFFFFL
                        || (method != 0 && method != 8) || (flags & 1) != 0 || pos + 46 + nameLen + extraLen + commentLen > cdSize) {
                        return null;
                    }
                    String entryName = new String(cd.array(), pos + 46, nameLen, StandardCharsets.UTF_8);
                    pos += 46 + nameLen + extraLen + commentLen;
                    if (unsafe(entryName)) {
                        throw new IOException(name + " has an entry that points outside the jar: " + entryName);
                    }
                    times.put(entryName, dosToJavaTime(dosTime, dosDate));
                    if (entryName.endsWith("/")) {
                        continue;
                    }
                    order.add(entryName);
                    if (isPassive(entryName)) {
                        passive.put(entryName, new RawEntry(entryName, method, dosTime, dosDate, crc, compSize, uncompSize, localOffset));
                    } else {
                        lfh.clear();
                        readFully(ch, lfh, localOffset);
                        if (lfh.getInt(0) != 0x04034b50) {
                            return null;
                        }
                        int localNameLen = lfh.getShort(26) & 0xFFFF;
                        int localExtraLen = lfh.getShort(28) & 0xFFFF;
                        long dataOff = localOffset + 30L + localNameLen + localExtraLen;
                        if (dataOff + compSize > fileSize) {
                            return null;
                        }
                        byte[] comp = new byte[(int) compSize];
                        readFully(ch, ByteBuffer.wrap(comp), dataOff);
                        byte[] data;
                        if (method == 0) {
                            data = comp;
                        } else {
                            data = inflateBytes(inflater, comp, (int) uncompSize, infBuf);
                            if (data == null) {
                                return null;
                            }
                        }
                        files.put(entryName, data);
                    }
                }
            } finally {
                inflater.end();
            }
            return new Unpacked(files, times, passive.isEmpty() ? null : new Passive(jar, passive, order));
        }
    }

    private static byte[] inflateBytes(Inflater inflater, byte[] comp, int uncompSize, byte[] scratch) {
        inflater.reset();
        inflater.setInput(comp);
        if (uncompSize == 0) {
            return new byte[0];
        }
        byte[] out = new byte[uncompSize];
        int off = 0;
        try {
            while (!inflater.finished()) {
                if (off < out.length) {
                    int n = inflater.inflate(out, off, out.length - off);
                    if (n == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) {
                            return null;
                        }
                    } else {
                        off += n;
                    }
                } else {
                    int n = inflater.inflate(scratch);
                    if (n > 0) {
                        out = Arrays.copyOf(out, off + n);
                        System.arraycopy(scratch, 0, out, off, n);
                        off += n;
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break;
                    }
                }
            }
        } catch (DataFormatException bad) {
            return null;
        }
        return off == out.length ? out : Arrays.copyOf(out, off);
    }

    private static void readFully(FileChannel ch, ByteBuffer buf, long offset) throws IOException {
        long pos = offset;
        while (buf.hasRemaining()) {
            int n = ch.read(buf, pos);
            if (n < 0) {
                throw new EOFException("unexpected EOF in jar at " + pos);
            }
            pos += n;
        }
        buf.flip();
    }

    private static final ZoneId LOCAL_ZONE = ZoneId.systemDefault();

    private static long dosToJavaTime(int dosTime, int dosDate) {
        int year = ((dosDate >> 9) & 0x7F) + 1980;
        int month = Math.max(1, Math.min(12, (dosDate >> 5) & 0x0F));
        int day = Math.max(1, Math.min(31, dosDate & 0x1F));
        int hour = Math.min(23, (dosTime >> 11) & 0x1F);
        int minute = Math.min(59, (dosTime >> 5) & 0x3F);
        int second = Math.min(59, (dosTime & 0x1F) << 1);
        try {
            return LocalDateTime.of(year, month, day, hour, minute, second).atZone(LOCAL_ZONE).toInstant().toEpochMilli();
        } catch (DateTimeException invalid) {
            return LocalDateTime.of(1980, 1, 1, 0, 0, 0).atZone(LOCAL_ZONE).toInstant().toEpochMilli();
        }
    }

    private static int javaToDosTimeDate(long millis) {
        LocalDateTime ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), LOCAL_ZONE);
        int year = ldt.getYear() - 1980;
        if (year < 0) {
            return (1 << 21) | (1 << 16); // 1980-01-01 00:00:00 (JDK DOSTIME_BEFORE_1980)
        }
        int dosDate = ((Math.min(year, 127) << 9) | (ldt.getMonthValue() << 5) | ldt.getDayOfMonth()) & 0xFFFF;
        int dosTime = ((ldt.getHour() << 11) | (ldt.getMinute() << 5) | (ldt.getSecond() >> 1)) & 0xFFFF;
        return (dosDate << 16) | dosTime;
    }

    private static final class CountingOutputStream extends FilterOutputStream {
        long count;

        CountingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }
    }

    private record PreDeflated(long crc, byte[] comp) {}

    private static final class ExposeBaos extends ByteArrayOutputStream {
        ExposeBaos(int size) {
            super(size);
        }

        byte[] rawBuf() {
            return buf;
        }
    }

    /**
     * Minimal, deterministic ZIP32 writer supporting raw compressed pass-through for passive entries and reusable
     * Deflater + CRC32 for active entries. Every entry clears bit-3 data descriptor so local headers carry exact sizes.
     */
    private static final class FastZipWriter implements Closeable {
        private final OutputStream out;
        private final Deflater deflater;
        private final CRC32 crc = new CRC32();
        private final ExposeBaos cd = new ExposeBaos(8192);
        private final byte[] hdr = new byte[46];
        private final byte[] defOut = new byte[16384];
        private final ExposeBaos defBuf = new ExposeBaos(16384);
        private long offset;
        private int count;

        FastZipWriter(OutputStream out, int level) {
            this.out = out;
            this.deflater = new Deflater(level, true);
        }

        void writeDir(String name, long time) throws IOException {
            int dos = javaToDosTimeDate(time);
            writeRawBytes(name.getBytes(StandardCharsets.UTF_8), 0, dos & 0xFFFF, (dos >>> 16) & 0xFFFF, 0L, 0, 0, null, 0, 0);
        }

        void writePreDeflated(String name, int uncompLen, long crcVal, byte[] comp, long time) throws IOException {
            int dos = javaToDosTimeDate(time);
            writeRawBytes(name.getBytes(StandardCharsets.UTF_8), 8, dos & 0xFFFF, (dos >>> 16) & 0xFFFF, crcVal, comp.length, uncompLen, comp, 0, comp.length);
        }

        void writeEntry(String name, byte[] data, long time, boolean store) throws IOException {
            int dos = javaToDosTimeDate(time);
            int dosTime = dos & 0xFFFF;
            int dosDate = (dos >>> 16) & 0xFFFF;
            byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
            crc.reset();
            crc.update(data);
            long crcVal = crc.getValue();
            if (store || data.length == 0) {
                writeRawBytes(nameBytes, 0, dosTime, dosDate, crcVal, data.length, data.length, data, 0, data.length);
                return;
            }
            deflater.reset();
            deflater.setInput(data);
            deflater.finish();
            defBuf.reset();
            while (!deflater.finished()) {
                int n = deflater.deflate(defOut);
                if (n > 0) {
                    defBuf.write(defOut, 0, n);
                }
            }
            writeRawBytes(nameBytes, 8, dosTime, dosDate, crcVal, defBuf.size(), data.length, defBuf.rawBuf(), 0, defBuf.size());
        }

        void writeRaw(RawEntry raw, FileChannel ch, ByteBuffer lfh, byte[] copyBuf) throws IOException {
            lfh.clear();
            readFully(ch, lfh, raw.localOffset());
            int localNameLen = lfh.getShort(26) & 0xFFFF;
            int localExtraLen = lfh.getShort(28) & 0xFFFF;
            long dataOff = raw.localOffset() + 30L + localNameLen + localExtraLen;
            byte[] nameBytes = raw.name().getBytes(StandardCharsets.UTF_8);
            long localOff = offset;
            writeLocalHeader(nameBytes, raw.method(), raw.dosTime(), raw.dosDate(), raw.crc(), raw.compSize(), raw.uncompSize());
            long rem = raw.compSize();
            long pos = dataOff;
            while (rem > 0) {
                int chunk = (int) Math.min(rem, copyBuf.length);
                ByteBuffer bb = ByteBuffer.wrap(copyBuf, 0, chunk);
                readFully(ch, bb, pos);
                out.write(copyBuf, 0, chunk);
                pos += chunk;
                rem -= chunk;
                offset += chunk;
            }
            appendCentralDir(nameBytes, raw.method(), raw.dosTime(), raw.dosDate(), raw.crc(), raw.compSize(), raw.uncompSize(), localOff);
            count++;
        }

        private void writeRawBytes(byte[] nameBytes, int method, int dosTime, int dosDate, long crcVal, long compSize, long uncompSize, byte[] payload, int off, int len) throws IOException {
            long localOff = offset;
            writeLocalHeader(nameBytes, method, dosTime, dosDate, crcVal, compSize, uncompSize);
            if (payload != null && len > 0) {
                out.write(payload, off, len);
                offset += len;
            }
            appendCentralDir(nameBytes, method, dosTime, dosDate, crcVal, compSize, uncompSize, localOff);
            count++;
        }

        private void writeLocalHeader(byte[] nameBytes, int method, int dosTime, int dosDate, long crcVal, long compSize, long uncompSize) throws IOException {
            putInt(hdr, 0, 0x04034b50);
            putShort(hdr, 4, 20);
            putShort(hdr, 6, 0x0800);
            putShort(hdr, 8, method);
            putShort(hdr, 10, dosTime);
            putShort(hdr, 12, dosDate);
            putInt(hdr, 14, (int) crcVal);
            putInt(hdr, 18, (int) compSize);
            putInt(hdr, 22, (int) uncompSize);
            putShort(hdr, 26, nameBytes.length);
            putShort(hdr, 28, 0);
            out.write(hdr, 0, 30);
            out.write(nameBytes);
            offset += 30L + nameBytes.length;
        }

        private void appendCentralDir(byte[] nameBytes, int method, int dosTime, int dosDate, long crcVal, long compSize, long uncompSize, long localOff) throws IOException {
            putInt(hdr, 0, 0x02014b50);
            putShort(hdr, 4, 20);
            putShort(hdr, 6, 20);
            putShort(hdr, 8, 0x0800);
            putShort(hdr, 10, method);
            putShort(hdr, 12, dosTime);
            putShort(hdr, 14, dosDate);
            putInt(hdr, 16, (int) crcVal);
            putInt(hdr, 20, (int) compSize);
            putInt(hdr, 24, (int) uncompSize);
            putShort(hdr, 28, nameBytes.length);
            putShort(hdr, 30, 0);
            putShort(hdr, 32, 0);
            putShort(hdr, 34, 0);
            putShort(hdr, 36, 0);
            putInt(hdr, 38, 0);
            putInt(hdr, 42, (int) localOff);
            cd.write(hdr, 0, 46);
            cd.write(nameBytes);
        }

        void finish() throws IOException {
            long cdOffset = offset;
            byte[] cdBytes = cd.toByteArray();
            out.write(cdBytes);
            offset += cdBytes.length;
            putInt(hdr, 0, 0x06054b50);
            putShort(hdr, 4, 0);
            putShort(hdr, 6, 0);
            putShort(hdr, 8, count);
            putShort(hdr, 10, count);
            putInt(hdr, 12, cdBytes.length);
            putInt(hdr, 16, (int) cdOffset);
            putShort(hdr, 20, 0);
            out.write(hdr, 0, 22);
            offset += 22;
        }

        @Override
        public void close() {
            deflater.end();
        }

        private static void putShort(byte[] b, int o, int v) {
            b[o] = (byte) v;
            b[o + 1] = (byte) (v >>> 8);
        }

        private static void putInt(byte[] b, int o, int v) {
            b[o] = (byte) v;
            b[o + 1] = (byte) (v >>> 8);
            b[o + 2] = (byte) (v >>> 16);
            b[o + 3] = (byte) (v >>> 24);
        }
    }

    static void folders(ZipOutputStream out, Set<String> written, String file, Map<String, Long> times) throws IOException {
        for (int slash = file.indexOf('/'); slash >= 0; slash = file.indexOf('/', slash + 1)) {
            String folder = file.substring(0, slash + 1);
            if (written.add(folder)) {
                ZipEntry entry = new ZipEntry(folder);
                entry.setTime(times.getOrDefault(folder, 0L));
                out.putNextEntry(entry);
                out.closeEntry();
            }
        }
    }

    /** A jar of these files, in this order, each folder listed before its files, every time 0 (the same files write the same jar). */
    static byte[] zip(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(buffer)) {
            Set<String> written = new HashSet<>();
            for (var e : files.entrySet()) {
                folders(out, written, e.getKey(), Map.of());
                ZipEntry entry = new ZipEntry(e.getKey());
                entry.setTime(0L);
                out.putNextEntry(entry);
                out.write(e.getValue());
                out.closeEntry();
            }
        }
        return buffer.toByteArray();
    }

    /**
     * Lists a jar nested at path in the outermost jar's metadata, as the loader's jar-in-jar reads it: fabric.mod.json's
     * "jars" on Fabric; on NeoForge META-INF/jarjar/metadata.json with the library's group, artifact and version, the
     * range from that version up, so the loader keeps one copy however many mods nest it.
     */
    static void listNested(Map<String, byte[]> entries, boolean fabric, String path, String group, String artifact, String version) {
        if (fabric) {
            Map<String, Object> meta = Json.object(Json.parse(new String(entries.get("fabric.mod.json"), StandardCharsets.UTF_8)));
            List<Object> jars = new ArrayList<>(meta.get("jars") instanceof List<?> l ? l : List.of());
            jars.add(new LinkedHashMap<>(Map.of("file", path)));
            meta.put("jars", jars);
            entries.put("fabric.mod.json", Json.write(meta).getBytes(StandardCharsets.UTF_8));
            return;
        }
        byte[] list = entries.get("META-INF/jarjar/metadata.json");
        Map<String, Object> meta = list == null ? new LinkedHashMap<>() : Json.object(Json.parse(new String(list, StandardCharsets.UTF_8)));
        List<Object> jars = new ArrayList<>(meta.get("jars") instanceof List<?> l ? l : List.of());
        Map<String, Object> jar = new LinkedHashMap<>();
        // Keys put one by one: Map.of's order changes from one JVM to the next, and the same port must write the same jar.
        Map<String, Object> identifier = new LinkedHashMap<>();
        identifier.put("group", group);
        identifier.put("artifact", artifact);
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("range", "[" + version + ",)");
        range.put("artifactVersion", version);
        jar.put("identifier", identifier);
        jar.put("version", range);
        jar.put("path", path);
        jar.put("isObfuscated", false);
        jars.add(jar);
        meta.put("jars", jars);
        entries.put("META-INF/jarjar/metadata.json", Json.write(meta).getBytes(StandardCharsets.UTF_8));
    }

    /** An entry name that an unzip would write outside its folder: absolute, a drive, a backslash or a ".." part. */
    static boolean unsafe(String entry) {
        if (entry.isEmpty()) {
            return false;
        }
        char c0 = entry.charAt(0);
        if (c0 == '/' || entry.indexOf('\\') >= 0) {
            return true;
        }
        if (entry.length() >= 2 && entry.charAt(1) == ':' && ((c0 >= 'A' && c0 <= 'Z') || (c0 >= 'a' && c0 <= 'z'))) {
            return true;
        }
        for (int i = entry.indexOf(".."); i >= 0; i = entry.indexOf("..", i + 2)) {
            if ((i == 0 || entry.charAt(i - 1) == '/') && (i + 2 == entry.length() || entry.charAt(i + 2) == '/')) {
                return true;
            }
        }
        return false;
    }

    static byte[] unsigned(byte[] manifest) throws IOException {
        java.util.jar.Manifest m = new java.util.jar.Manifest(new ByteArrayInputStream(manifest));
        // Per-entry digests belong to the signature that was removed; everything else stays.
        for (var entry : m.getEntries().values()) {
            entry.keySet().removeIf(k -> k.toString().endsWith("-Digest"));
        }
        m.getEntries().values().removeIf(java.util.jar.Attributes::isEmpty);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.write(out);
        return out.toByteArray();
    }
}
