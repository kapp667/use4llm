package prod;

import java.util.List;

/** Joins the names of a set with commas, sorted. */
public final class Names {
    public static String join(List<String> names) {
        return names.stream().sorted().reduce((a, b) -> a + ", " + b).orElse("{}");
    }
}
