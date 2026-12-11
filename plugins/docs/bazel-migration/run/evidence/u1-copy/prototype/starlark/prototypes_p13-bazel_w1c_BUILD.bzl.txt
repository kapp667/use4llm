# W1c probe: the JavaFX jars of both classifiers, fetched on Linux. Throwaway.
genrule(
    name = "javafx_jars",
    srcs = [
        "@use_maven_win//:org_openjfx_javafx_base_win",
        "@use_maven_win//:org_openjfx_javafx_graphics_win",
        "@use_maven_win//:org_openjfx_javafx_controls_win",
        "@use_maven_win//:org_openjfx_javafx_fxml_win",
        "@use_maven_win//:org_openjfx_javafx_web_win",
        "@use_maven_win//:org_openjfx_javafx_media_win",
        "@use_maven_win//:org_openjfx_javafx_swing_win",
        "@use_maven//:org_openjfx_javafx_base_linux",
        "@use_maven//:org_openjfx_javafx_graphics_linux",
        "@use_maven//:org_openjfx_javafx_controls_linux",
        "@use_maven//:org_openjfx_javafx_fxml_linux",
        "@use_maven//:org_openjfx_javafx_web_linux",
        "@use_maven//:org_openjfx_javafx_media_linux",
        "@use_maven//:org_openjfx_javafx_swing_linux",
    ],
    outs = ["javafx_jars.txt"],
    cmd = "for f in $(SRCS); do echo \"$$(sha256sum $$f | cut -c1-64) $$(wc -c < $$f) $$(basename $$f)\"; done > $@",
)
