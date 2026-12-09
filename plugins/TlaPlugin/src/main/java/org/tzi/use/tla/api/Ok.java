package org.tzi.use.tla.api;

public record Ok<T>(T value) implements Outcome<T> {
}
