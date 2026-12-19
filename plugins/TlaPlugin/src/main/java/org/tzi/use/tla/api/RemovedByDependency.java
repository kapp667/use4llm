package org.tzi.use.tla.api;

/** The removed element that this one reads, writes or belongs to. */
public record RemovedByDependency(ElementRef reads) implements Removed {
}
