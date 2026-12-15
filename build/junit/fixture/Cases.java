package build.junit.fixture;

import org.junit.jupiter.api.Test;

/** Four cases that pass. runner_test.sh runs them under a filter and under shards. */
public final class Cases {
    @Test void alpha() {}
    @Test void beta() {}
    @Test void gamma() {}
    @Test void delta() {}
}
