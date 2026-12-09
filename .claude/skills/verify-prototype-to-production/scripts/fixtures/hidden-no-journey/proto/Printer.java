package proto;

/** Prints an expression tree as TLA+ text. */
public final class Printer {
    public static String print(Object node, int depth) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            out.append("  ");
        }
        if (node instanceof String s) {
            out.append(s.replace("'", "\\'"));
        } else if (node instanceof Integer n) {
            out.append(n < 0 ? "(" + n + ")" : n.toString());
        } else {
            throw new IllegalArgumentException("unknown node " + node);
        }
        return out.toString();
    }
}
