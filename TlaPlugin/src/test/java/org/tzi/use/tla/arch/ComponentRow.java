package org.tzi.use.tla.arch;

import java.util.Set;

/** One row of components.tsv. */
record ComponentRow(String name, String pkg, Set<String> portsUsed, Set<String> mayUse) {
}
