import java.lang.annotation.*;
import java.nio.*;

@Retention(RetentionPolicy.RUNTIME) @interface Missing { int value(); String name(); int[] list(); }
@Retention(RetentionPolicy.RUNTIME) @interface Gone { short code(); }
@Missing(value = 0x1234, name = "x", list = {1, -2, 70000}) @Gone(code = -5)
class Holder {}

class AnnotationCaller {
    // Missing annotation types are skipped only if every u2 length was read right.
    static int probe(int step) {
        return step == 1 ? Holder.class.getAnnotations().length + 7 : Holder.class.getDeclaredAnnotations().length + 11;
    }
}

class BufferCaller {
    static int pack(short value, Buffer buffer) { return (value << 16) | (buffer.position() & 0xFFFF); }
    static int failure(IndexOutOfBoundsException e, Buffer buffer) {
        return (e.getClass() == IndexOutOfBoundsException.class ? 2000 : -6) + buffer.position();
    }
    static int probe(int step) {
        byte[] data = {0x11, (byte) 0x80, 0x00, (byte) 0xFF, (byte) 0xFE, 0x7F, (byte) 0xFF, 0x01, 0x02};
        ByteBuffer rel = ByteBuffer.wrap(data, 1, 6);
        ByteBuffer ro = ByteBuffer.wrap(data).position(3).slice().asReadOnlyBuffer();
        switch (step) {
        case 1: return pack(rel.getShort(), rel);
        case 2: rel.getShort(); return pack(rel.getShort(), rel);
        case 3: return pack(rel.order(ByteOrder.LITTLE_ENDIAN).getShort(), rel);
        case 4: { ByteBuffer s = rel.position(3).slice().order(ByteOrder.LITTLE_ENDIAN); s.getShort(); return pack(s.getShort(), s); }
        case 5: rel.position(6);
            try { rel.getShort(); return -1; }
            catch (BufferUnderflowException e) { return e.getClass() == BufferUnderflowException.class ? 1000 + rel.position() : -2; }
        case 6: rel.put(1, (byte) 0x12); return pack(rel.getShort(), rel);
        case 7: return pack(ro.getShort(0), ro);
        case 8: return pack(ro.order(ByteOrder.LITTLE_ENDIAN).getShort(1), ro);
        case 9: ro.position(2); return pack(ro.getShort(4), ro);
        case 10: data[3] = 0x01; return pack(ro.getShort(0), ro);
        case 11: try { ro.position(1).getShort(5); return -3; }
            catch (IndexOutOfBoundsException e) { return failure(e, ro); }
        case 12: try { ro.getShort(-1); return -4; }
            catch (IndexOutOfBoundsException e) { return failure(e, ro); }
        case 13: ByteBuffer one = ByteBuffer.wrap(data, 0, 1);
            try { one.getShort(0); return -5; }
            catch (IndexOutOfBoundsException e) { return failure(e, one); }
        // JDK 21 Buffer.IOOBE_FORMATTER drops the Preconditions message.
        case 14:
            String empty = "";
            if (new RuntimeException(empty).getMessage() != empty ||
                new RuntimeException((String)null).getMessage() != null) return -7;
            try { ro.getShort(9); return -6; }
            catch (IndexOutOfBoundsException e) { String m = e.getMessage(); return m == null ? 1 : m.isEmpty() ? 2 : 0; }
        default: throw new AssertionError();
        }
    }
    // Sibling read through the same uninitialized accessor; no shim serves it.
    static int control() { return ByteBuffer.wrap(data()).getChar(); }
    static byte[] data() { return new byte[] {0x12, 0x34}; }
}

public class HeapShortCalls {
    public static void main(String[] args) {
        for (int step = 1; step <= 2; step++) System.out.println(AnnotationCaller.probe(step));
        for (int step = 1; step <= 14; step++) System.out.println(BufferCaller.probe(step));
        System.out.println(BufferCaller.control());
    }
}
