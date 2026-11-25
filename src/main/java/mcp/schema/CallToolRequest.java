/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

import java.util.Map;
import java.util.Objects;

/**
 * The parameters of {@code tools/call}.
 */
public final class CallToolRequest implements Request {

	private final String name;

	private final Map<String, Object> arguments;

	/**
	 * Create a call to the named tool with no arguments.
	 */
	public CallToolRequest(String name) {
		this(name, Map.of());
	}

	/**
	 * Create a call to the named tool with the given arguments.
	 */
	public CallToolRequest(String name, Map<String, Object> arguments) {
		this.name = Objects.requireNonNull(name, "name must not be null");
		this.arguments = Map.copyOf(arguments);
	}

	/**
	 * Return the name of the tool to call.
	 */
	public String name() {
		return this.name;
	}

	/**
	 * Return the arguments to call the tool with.
	 */
	public Map<String, Object> arguments() {
		return this.arguments;
	}

	@Override
	public boolean equals(Object other) {
		return (other instanceof CallToolRequest that &&
				this.name.equals(that.name) && this.arguments.equals(that.arguments));
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.name, this.arguments);
	}

	@Override
	public String toString() {
		return "CallToolRequest[name=" + this.name + ", arguments=" + this.arguments + "]";
	}

}
