B='$SCRATCH/u2/work/use/'
def edit(path, pairs):
    s=open(path,newline='').read()
    nl='\r\n' if '\r\n' in s else '\n'
    for old,new in pairs:
        old=old.replace('\n',nl); new=new.replace('\n',nl)
        assert old in s, (path, old)
        s=s.replace(old,new,1)
    open(path,'w',newline='').write(s)

edit(B+'use-gui/src/main/java/org/tzi/use/main/shell/Shell.java', [
("""		} else if (line.startsWith("??")) {
			cmdQuery(line.substring(2).trim(), true);""",
"""		} else if (isBlockedByConstants(line)) {
			Log.error("Error: The model constants " + String.join(", ", fSession.system().model().constants().keySet())
					+ " have no values. Give them first with the command `constants'.");
		} else if (line.startsWith("??")) {
			cmdQuery(line.substring(2).trim(), true);"""),
("	/**\n	 * Gives the model constants their values:",
"""	/**
	 * A model with constants evaluates and changes nothing until its
	 * constants have values (TLA+: no behaviour without CONSTANT values).
	 */
	private boolean isBlockedByConstants(String line) {
		if (!(line.startsWith("?") || line.startsWith("!") || line.startsWith(":")
				|| line.equals("check") || line.startsWith("check ") || line.startsWith("gen ")))
			return false;
		if (!fSession.hasSystem())
			return false;
		MSystem system = fSession.system();
		return !system.model().constants().isEmpty() && !system.hasConstantValues();
	}

	/**
	 * Gives the model constants their values:"""),
])
edit(B+'use-core/src/main/java/org/tzi/use/uml/sys/MSystem.java', [
("	/** @return the value of constant <code>name</code>",
"	public boolean hasConstantValues() {\n		return !fConstantValues.isEmpty();\n	}\n\n	/** @return the value of constant <code>name</code>"),
])
print('ok')
