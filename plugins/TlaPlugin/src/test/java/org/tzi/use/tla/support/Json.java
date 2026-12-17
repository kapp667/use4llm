package org.tzi.use.tla.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the JSON that the plugin writes: objects (keys kept in file order), arrays, strings, integers, true, false and
 * null. Anything after the value is an error, so a file with two objects does not parse.
 */
public final class Json {
	private final String text;
	private int at;

	private Json(String text) {
		this.text = text;
	}

	/** The value of the text: a Map in key order, a List, a String, a Long, a Boolean or null. */
	public static Object parse(String text) {
		Json json = new Json(text);
		Object value = json.value();
		json.skipSpace();
		if (json.at != text.length()) {
			throw json.fail("text after the value");
		}
		return value;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> object(String text) {
		return (Map<String, Object>) parse(text);
	}

	private AssertionError fail(String why) {
		return new AssertionError("JSON: " + why + " at " + at + " in " + text);
	}

	private void skipSpace() {
		while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
			at++;
		}
	}

	private char peek() {
		skipSpace();
		if (at >= text.length()) {
			throw fail("end of text");
		}
		return text.charAt(at);
	}

	private void expect(char c) {
		if (peek() != c) {
			throw fail("expected " + c);
		}
		at++;
	}

	private Object value() {
		char c = peek();
		if (c == '{') {
			return object();
		}
		if (c == '[') {
			return array();
		}
		if (c == '"') {
			return string();
		}
		for (String word : List.of("true", "false", "null")) {
			if (text.startsWith(word, at)) {
				at += word.length();
				return word.equals("null") ? null : Boolean.valueOf(word);
			}
		}
		int start = at;
		while (at < text.length() && (text.charAt(at) == '-' || Character.isDigit(text.charAt(at)))) {
			at++;
		}
		if (start == at) {
			throw fail("no value");
		}
		return Long.valueOf(text.substring(start, at));
	}

	private Map<String, Object> object() {
		Map<String, Object> map = new LinkedHashMap<>();
		expect('{');
		if (peek() == '}') {
			at++;
			return map;
		}
		do {
			String key = string();
			expect(':');
			if (map.put(key, value()) != null) {
				throw fail("duplicate key " + key);
			}
		} while (more('}'));
		return map;
	}

	private List<Object> array() {
		List<Object> list = new ArrayList<>();
		expect('[');
		if (peek() == ']') {
			at++;
			return list;
		}
		do {
			list.add(value());
		} while (more(']'));
		return list;
	}

	/** After an element: true on a comma, false on the closing character. */
	private boolean more(char close) {
		char c = peek();
		at++;
		if (c == ',') {
			return true;
		}
		if (c == close) {
			return false;
		}
		throw fail("expected , or " + close);
	}

	private String string() {
		expect('"');
		StringBuilder out = new StringBuilder();
		while (at < text.length() && text.charAt(at) != '"') {
			char c = text.charAt(at++);
			if (c == '\\') {
				char e = text.charAt(at++);
				switch (e) {
					case 'n' -> out.append('\n');
					case 't' -> out.append('\t');
					case 'r' -> out.append('\r');
					case 'b' -> out.append('\b');
					case 'f' -> out.append('\f');
					case 'u' -> {
						out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
						at += 4;
					}
					default -> out.append(e);
				}
			} else {
				out.append(c);
			}
		}
		expect('"');
		return out.toString();
	}
}
