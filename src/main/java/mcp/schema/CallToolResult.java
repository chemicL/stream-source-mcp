/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

import java.util.Objects;

/**
 * The result of {@code tools/call}.
 */
public final class CallToolResult implements Result {

	private final String text;

	private final boolean isError;

	/**
	 * Create a successful result with the given text.
	 */
	public CallToolResult(String text) {
		this(text, false);
	}

	/**
	 * Create a result with the given text.
	 * @param text the text content of the result
	 * @param isError whether the tool failed, which it reports as a result for the
	 * model to see, not as a protocol error
	 */
	public CallToolResult(String text, boolean isError) {
		this.text = Objects.requireNonNull(text, "text must not be null");
		this.isError = isError;
	}

	/**
	 * Return the text content of the result.
	 */
	public String text() {
		return this.text;
	}

	/**
	 * Return whether the tool failed.
	 */
	public boolean isError() {
		return this.isError;
	}

	@Override
	public boolean equals(Object other) {
		return (other instanceof CallToolResult that && this.text.equals(that.text) && this.isError == that.isError);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.text, this.isError);
	}

	@Override
	public String toString() {
		return "CallToolResult[text=" + this.text + ", isError=" + this.isError + "]";
	}

}
