public final class StandardStreamsCalls {
    private static int print(int input) {
        System.out.println("standard output");
        System.err.println("standard error");
        return input + 1;
    }

    public static int probe(int input) {
        var out = System.out;
        var err = System.err;
        if (out == null || err == null || out == err || out != System.out || err != System.err) {
            return -1;
        }
        int result = print(input);
        return out.checkError() || err.checkError() ? -2 : result;
    }

    public static void main(String[] args) {
        int result = probe(0);
        if (result != 1) {
            throw new AssertionError("System stream bindings: " + result);
        }
    }
}
