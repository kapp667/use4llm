package org.tzi.use.tla.support;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.tzi.use.parser.use.USECompiler;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.ModelFactory;

/** Compiles USE model text for the tests. */
public final class Models {
	private Models() {
	}

	public static MModel compile(String text) {
		StringWriter err = new StringWriter();
		MModel model = USECompiler.compileSpecification(
				new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "test.use", new PrintWriter(err), new ModelFactory());
		if (model == null) {
			throw new AssertionError("model does not compile:\n" + err + "\n" + text);
		}
		return model;
	}

	public static MModel compile(Path file) {
		try {
			return compile(Files.readString(file));
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static String ann(String args) {
		return args.isEmpty() ? "" : "@tla(" + args + ")\n";
	}

	/**
	 * A small model with one annotation slot per kind of element: model M, class C, operation op(p), query q,
	 * and invariant ok. Each slot holds the text between the parentheses of @tla(...); an empty slot adds none.
	 */
	public static String annotated(String model, String cls, String op, String query, String invariant) {
		return ann(model) + "model M\n\n" + ann(cls) + "class C\nattributes\n  n : Integer init: 0\noperations\n"
				+ "  " + ann(op).replace("\n", "\n  ") + "op(p : Integer)\n  begin\n    self.n := p\n  end\n"
				+ "  " + ann(query).replace("\n", "\n  ") + "q() : Boolean = self.n > 0\n"
				+ "  r() : Boolean = self.n > 1\nend\n\nconstraints\ncontext C\n  " + ann(invariant).replace("\n", "\n  ")
				+ "inv ok: self.n >= 0\n";
	}

	/** A class with one process operation run(). */
	public static String withProcess(String cls, String op) {
		return "model M\n\n" + ann(cls) + "class C\nattributes\n  n : Integer init: 0\noperations\n"
				+ "  " + ann(op).replace("\n", "\n  ") + "process run()\n  begin\n    label Go: self.n := 1\n  end\nend\n";
	}

	/** A class with one operation op(m : Map(Integer, String)). */
	public static String withMapParameter(String op) {
		return "model M\n\n@tla(objects=\"1\")\nclass C\nattributes\n  n : Integer init: 0\noperations\n"
				+ "  " + ann(op).replace("\n", "\n  ") + "op(m : Map(Integer, String))\n  begin\n    self.n := 1\n  end\nend\n";
	}
}
