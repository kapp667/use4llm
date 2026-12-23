# Spec: a refusal names the construct, not the Java class

For the owner of `BodyLowering`, `ExprLowering` and `StateLowering`. The change is not in the tried diff of PS.

## Behavior today (read, one row measured)

Four refusals print a Java class name with `getClass().getSimpleName()`:

| Place | Code | Text |
| --- | --- | --- |
| `read/ExprLowering.java:101` | `UNKNOWN_EXPRESSION` | `expression ExpIterate is not supported.` (measured) |
| `read/BodyLowering.java:417` | `UNKNOWN_STATEMENT` | `statement M...Statement` |
| `read/BodyLowering.java:449` | `UNKNOWN_STATEMENT` | `statement value MRValue...` |
| `read/StateLowering.java:521` | `UNKNOWN_MODEL_ELEMENT` | `the ConcurrentCalls role of C::op`, or `ProcessBody` |

The code and the element are right, and the run is refused, so no answer is wrong. The user cannot find the class name in the model.

## Behavior required

The text shows the source of the construct: the expression or the statement as USE prints it, and the role as the setting `calls="N"` or the keyword `process`.

## Smallest change

Replace `getSimpleName()` by the `toString()` of the expression or statement at the first three places. At the fourth, print the setting. A test per place feeds a construct that the plugin does not know. Broken variant: the class name.
