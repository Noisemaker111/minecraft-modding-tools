package sun.nio.fs;

/**
 * Behind start-check's wall (tools/nogame/MmtWall.java) Java says no file may be written, even one the start has just
 * written itself. Its access check (Files.isWritable, checkAccess) reads a file's access list without its integrity
 * label and has Windows' AccessCheck judge that: with no label, AccessCheck takes the file for medium integrity, which a
 * container (low integrity) may not write. A zip file system opened on such a file is then read-only, and Fabric's
 * first start cannot write the game jar it remaps ("the jar file ... can't be written": a new Fabric 1.20.6 server, with
 * no mods, on Java 21). Here the check asks Windows itself instead: the file is opened
 * with the rights asked for, as any write would open it. Put into java.base beside the class that calls it
 * (MmtPathPatch points WindowsFileSystemProvider's one call of hasDesiredAccess here); only walled starts on Windows
 * run with it.
 */
final class MmtAccess {

    private static final int ACCESS_DENIED = 5, SHARING_VIOLATION = 32;
    private static final int SHARE_ALL = 0x1 | 0x2 | 0x4, OPEN_EXISTING = 3, BACKUP_SEMANTICS = 0x02000000;

    private MmtAccess() {}

    /** rights: FILE_READ_DATA, FILE_WRITE_DATA and FILE_EXECUTE, as checkAccess asks. A folder is opened as a folder. */
    static boolean hasDesiredAccess(WindowsPath file, int rights) throws java.io.IOException {
        try {
            long handle = WindowsNativeDispatcher.CreateFile(file.getPathForWin32Calls(), rights, SHARE_ALL, OPEN_EXISTING, BACKUP_SEMANTICS);
            WindowsNativeDispatcher.CloseHandle(handle);
            return true;
        } catch (WindowsException refused) {
            if (refused.lastError() == ACCESS_DENIED) return false;
            // Windows checks the rights before whether another program holds the file: refused only that, the rights are there.
            if (refused.lastError() == SHARING_VIOLATION) return true;
            refused.rethrowAsIOException(file);
            return false;
        }
    }

    /**
     * What a file store asks of its drive's root, which no container may open: refused that, a volume of no known name
     * and no flags, so not read-only. That is Windows' own answer where it matters: checkAccess asks the store only once
     * hasDesiredAccess opened the file with the rights asked for, and Windows opens nothing for writing on a read-only
     * volume. MmtPathPatch points WindowsFileStore's one call of GetVolumeInformation here.
     */
    static WindowsNativeDispatcher.VolumeInformation GetVolumeInformation(String root) throws WindowsException {
        try {
            return WindowsNativeDispatcher.GetVolumeInformation(root);
        } catch (WindowsException refused) {
            if (refused.lastError() != ACCESS_DENIED) throw refused;
            try {
                java.lang.reflect.Constructor<WindowsNativeDispatcher.VolumeInformation> made = WindowsNativeDispatcher.VolumeInformation.class.getDeclaredConstructor();
                made.setAccessible(true);
                WindowsNativeDispatcher.VolumeInformation volume = made.newInstance();
                for (String name : new String[] {"fileSystemName", "volumeName"}) {
                    java.lang.reflect.Field field = WindowsNativeDispatcher.VolumeInformation.class.getDeclaredField(name);
                    field.setAccessible(true);
                    field.set(volume, "");
                }
                return volume;
            } catch (ReflectiveOperationException | RuntimeException unknown) {
                throw refused;
            }
        }
    }
}
