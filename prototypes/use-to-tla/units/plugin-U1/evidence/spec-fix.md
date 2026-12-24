# U1 fix round: spec

The U1 formal check `verify-tla-plugin-pipeline` found two failures on the real plugin. This spec states the required behavior. It adds to the U1 spec and wins over it where they differ.

## F1. An I/O failure in the output folder is a refusal, not a stack trace

Measured: a model is loaded, the output folder holds a generated `ConstProbe.tla`, and the folder does not allow deleting it. `tla out` makes `SpecWriter.clear` throw `UncheckedIOException`. `TlaCommand` catches only `InternalError`, so USE prints a Java stack trace and two lines `tla: Operation not permitted`, with no refusal code. The generated file stays.

Required:

| Claim | Input | Expected |
| --- | --- | --- |
| F1a | Any I/O failure while `SpecWriter` clears or writes in the output folder | One `OUTPUT_UNWRITABLE` refusal line, with the template of U1 spec section 2. No stack trace, no other line from the failure. Exit 2 under `-q` |
| F1b | The same | No file in the output folder changes: each file keeps its sha256, and no file is added |
| F1c | The same, through the in-process port of `SpecWriter` | The call returns `Refused` with code `OUTPUT_UNWRITABLE`, and throws nothing |

The test must trigger the failure the same way whether it runs as root or not. GitHub runners run as a normal user. As root, `chmod` does not stop a delete. Find one trigger that works for both, for example an entry named like a generated file whose read or delete fails for every user, and show it failing for the intended reason in both settings if you can, or say which one you could show.

## F2. With no model loaded, the plugin changes no file

Decided: with no model loaded, the plugin cannot know which spec in the output folder belongs to the model, so it refuses with `NO_MODEL` and changes no file. A generated file of an earlier model stays. This is the behavior today. The formal check's no-model cases are wrong and change; the code does not.
