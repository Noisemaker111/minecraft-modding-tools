import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public final class CommonComponentCalls {
    private static int writes;

    public static int spaceContents() {
        return CommonComponents.space().getString().equals(" ") ? 1 : 0;
    }

    public static int isolatedMutation() {
        var first = CommonComponents.space();
        var second = CommonComponents.space();
        if (first == second || first == CommonComponents.SPACE) return 0;
        first.append(Component.literal("changed"));
        if (!first.getString().equals(" changed")) return 0;
        if (!second.getString().equals(" ")) return 0;
        return CommonComponents.SPACE.getString().equals(" ") ? 1 : 0;
    }

    public static int optionIdentity() {
        if (CommonComponents.optionStatus(true) != CommonComponents.OPTION_ON) return 0;
        if (CommonComponents.optionStatus(false) != CommonComponents.OPTION_OFF) return 0;
        return CommonComponents.OPTION_ON != CommonComponents.OPTION_OFF ? 1 : 0;
    }

    public static int nullNarration() {
        CommonComponents.joinForNarration((Component[]) null);
        return 0;
    }

    public static int lengthAfterWrite(int size) {
        writes++;
        Object[] values = size < 0 ? null : new Object[size];
        int length = values.length;
        writes += 10;
        return length;
    }

    public static int caughtLength(int size) {
        try {
            return lengthAfterWrite(size);
        } catch (NullPointerException expected) {
            return writes;
        }
    }

    public static int snapshot() {
        return writes;
    }

    private static void record(String method, String signature, String input, String result) {
        System.out.printf("CommonComponentCalls\t%s\t%s\t%s\t%s\ttrace:%d%n", method, signature, input, result, snapshot());
    }

    private static void lengthCase(int size) {
        String result;
        try {
            result = Integer.toString(lengthAfterWrite(size));
        } catch (NullPointerException expected) {
            result = "throws:java/lang/NullPointerException";
        }
        record("lengthAfterWrite", "(I)I", Integer.toString(size), result);
    }

    public static void main(String[] args) {
        record("spaceContents", "()I", "", Integer.toString(spaceContents()));
        record("isolatedMutation", "()I", "", Integer.toString(isolatedMutation()));
        record("optionIdentity", "()I", "", Integer.toString(optionIdentity()));
        String result;
        try {
            result = Integer.toString(nullNarration());
        } catch (NullPointerException expected) {
            result = "throws:java/lang/NullPointerException";
        }
        record("nullNarration", "()I", "", result);
        lengthCase(0);
        lengthCase(2);
        lengthCase(-1);
        record("caughtLength", "(I)I", "-1", Integer.toString(caughtLength(-1)));
    }
}
