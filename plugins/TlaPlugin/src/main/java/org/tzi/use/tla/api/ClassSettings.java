package org.tzi.use.tla.api;

/** The pool of a class: its size, whether the environment creates objects, and whether the pool is symmetric. */
public record ClassSettings(PoolSize objects, boolean envCreates, boolean symmetry) {
}
