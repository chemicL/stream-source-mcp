/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

import java.util.List;

/**
 * The result of {@code tools/list}.
 */
public final class ListToolsResult implements Result {

	private final List<String> tools;

	/**
	 * Create a result with the given tools.
	 * @param tools the names of the tools
	 */
	public ListToolsResult(List<String> tools) {
		this.tools = List.copyOf(tools);
	}

	/**
	 * Return the names of the tools, in the order the server lists them.
	 */
	public List<String> tools() {
		return this.tools;
	}

	@Override
	public boolean equals(Object other) {
		return (other instanceof ListToolsResult that && this.tools.equals(that.tools));
	}

	@Override
	public int hashCode() {
		return this.tools.hashCode();
	}

	@Override
	public String toString() {
		return "ListToolsResult[tools=" + this.tools + "]";
	}

}
