package org.tzi.use.tla.api;

/** The one role an operation has. The settings parser refuses an operation with two. */
public sealed interface OpRole permits Query, SettingsStep, ConcurrentCalls, ProcessBody, Helper {
}
