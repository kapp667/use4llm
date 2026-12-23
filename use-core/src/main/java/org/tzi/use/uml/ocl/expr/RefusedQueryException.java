/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2004 Mark Richters, University of Bremen
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.tzi.use.uml.ocl.expr;

/**
 * Thrown when USE refuses a query call: a precondition is not true, or a
 * precondition or postcondition cannot be evaluated. The message names the
 * call and the condition.
 */
public class RefusedQueryException extends MultiplicityViolationException {
	private static final long serialVersionUID = 1L;

	public RefusedQueryException(String message) {
		super(message);
	}
}
