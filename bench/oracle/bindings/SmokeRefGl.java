import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.system.MemoryUtil;

/** The GLFW and OpenGL half of SmokeRef, compiled only for versions that ship GLFW. */
public final class SmokeRefGl {
    public static void run() {
        System.out.println("GLFW init=" + (GLFW.glfwInit() ? 1 : 0));
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, 0);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window = GLFW.glfwCreateWindow(64, 64, "mmt", 0, 0);
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        GL11.glClearColor(0.25f, 0.5f, 0.75f, 1f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        ByteBuffer pixel = MemoryUtil.memAlloc(4);
        GL11.glReadPixels(0, 0, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        String version = GL11.glGetString(GL11.GL_VERSION), renderer = GL11.glGetString(GL11.GL_RENDERER);
        int[] names = new int[4];
        GL15.glGenBuffers(names);
        System.out.println("GL clear_rgba=" + Integer.toUnsignedString(pixel.getInt(0)) + " buffer4=" + names[3] + " error=" + GL11.glGetError()
                + " version=\"" + version + "\" renderer=\"" + renderer + "\"");
        GLFW.glfwDestroyWindow(window);
        GLFW.glfwTerminate();
    }
}
