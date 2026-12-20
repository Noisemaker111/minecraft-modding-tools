import jdk.internal.misc.PreviewFeatures;

public final class PreviewCalls {
    public static int check() {
        boolean first = PreviewFeatures.isEnabled();
        try {
            PreviewFeatures.ensureEnabled();
            return first && PreviewFeatures.isEnabled() ? 1 : -1;
        } catch (UnsupportedOperationException disabled) {
            return !first && !PreviewFeatures.isEnabled() ? 0 : -2;
        }
    }

    public static void main(String[] args) {
        System.out.println(check());
    }
}
