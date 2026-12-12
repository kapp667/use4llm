package w1b;

import org.tzi.use.runtime.gui.impl.StyleInfoProvider;

/** Calls a getter that only Lombok generates (StyleInfoProvider has no hand-written getTargetClass). */
public final class LombokCaller {
    private LombokCaller() {}

    public static String targetName(StyleInfoProvider p) {
        return p.getTargetClass().getName();
    }
}
