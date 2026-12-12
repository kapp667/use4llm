package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.FiniteDomain;

/** Parses the value of a domain key: a range "lo..hi" or a space-separated list of literals of one basic type. */
final class Domains {
	/** A range is refused above this many values, so that a typo cannot ask TLC for a billion values. */
	private static final long MAX_VALUES = 100_000;
	private static final Pattern TOKEN = Pattern.compile("'[^']*'|\\S+");
	private static final Pattern INTEGER = Pattern.compile("-?[0-9]+");
	private static final Pattern RANGE = Pattern.compile("(-?[0-9]+)\\.\\.(-?[0-9]+)");

	private Domains() {
	}

	/** The domain, or empty when the value is empty, unparsable or not of the type. */
	static Optional<FiniteDomain> parse(BasicType type, String value) {
		Set<Object> values = new LinkedHashSet<>();
		Matcher tokens = TOKEN.matcher(value);
		while (tokens.find()) {
			if (!add(type, tokens.group(), values)) {
				return Optional.empty();
			}
		}
		if (values.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new FiniteDomain(type, new ArrayList<>(values)));
	}

	private static boolean add(BasicType type, String token, Set<Object> values) {
		return switch (type) {
			case INTEGER -> addInteger(token, values);
			case STRING -> addString(token, values);
			case BOOLEAN -> addBoolean(token, values);
		};
	}

	private static boolean addInteger(String token, Set<Object> values) {
		Matcher range = RANGE.matcher(token);
		if (range.matches()) {
			long lo = Long.parseLong(range.group(1));
			long hi = Long.parseLong(range.group(2));
			if (lo > hi || hi - lo >= MAX_VALUES || lo < Integer.MIN_VALUE || hi > Integer.MAX_VALUE) {
				return false;
			}
			for (long i = lo; i <= hi; i++) {
				values.add((int) i);
			}
			return true;
		}
		if (!INTEGER.matcher(token).matches()) {
			return false;
		}
		try {
			values.add(Integer.parseInt(token));
			return true;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	private static boolean addString(String token, Set<Object> values) {
		if (token.length() < 2 || !token.startsWith("'") || !token.endsWith("'")) {
			return false;
		}
		values.add(token.substring(1, token.length() - 1));
		return true;
	}

	private static boolean addBoolean(String token, Set<Object> values) {
		if (!token.equals("true") && !token.equals("false")) {
			return false;
		}
		values.add(Boolean.valueOf(token));
		return true;
	}
}
