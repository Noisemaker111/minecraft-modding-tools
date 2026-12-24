import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

/** The reference lines for the generated package's `smoke`: the same real calls through LWJGL's own API on HotSpot. */
public final class SmokeRef {
    public static void main(String[] args) throws Exception {
        byte[] png = Files.readAllBytes(Path.of(args[0]));
        ByteBuffer in = MemoryUtil.memAlloc(png.length).put(png).flip();
        IntBuffer x = MemoryUtil.memAllocInt(1), y = MemoryUtil.memAllocInt(1), c = MemoryUtil.memAllocInt(1);
        ByteBuffer pixels = STBImage.stbi_load_from_memory(in, x, y, c, 4);
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < x.get(0) * y.get(0) * 4; i++) hash = (hash ^ (pixels.get(i) & 0xff)) * 0x100000001b3L;
        System.out.println("STB width=" + x.get(0) + " height=" + y.get(0) + " comp=" + c.get(0) + " rgba_fnv=" + Long.toUnsignedString(hash));

        long device = ALC10.alcOpenDevice((ByteBuffer) null);
        long context = ALC10.alcCreateContext(device, (IntBuffer) null);
        boolean current = ALC10.alcMakeContextCurrent(context);
        AL.createCapabilities(ALC.createCapabilities(device));
        IntBuffer ids = MemoryUtil.memAllocInt(2);
        AL10.alGenSources(ids);
        int error = AL10.alGetError();
        boolean distinct = ids.get(0) != ids.get(1);
        ALC10.alcMakeContextCurrent(0);
        ALC10.alcDestroyContext(context);
        boolean closed = ALC10.alcCloseDevice(device);
        System.out.println("AL current=" + (current ? 1 : 0) + " two_sources=" + distinct + " error=" + error + " closed=" + (closed ? 1 : 0));

        if (args.length > 1) Class.forName(args[1]).getMethod("run").invoke(null);
    }
}
