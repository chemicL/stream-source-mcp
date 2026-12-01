/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.Objects;

/**
 * What a {@link McpFeature} answers a request with: a single {@link Result}, which
 * Streamable HTTP sends as {@code application/json}, or a {@link Streaming} body that
 * can send notifications before its result, which it sends as {@code text/event-stream}.
 */
public abstract class McpResponse<R extends mcp.schema.Result> {

	private McpResponse() {
	}

	/**
	 * Answer with a single result.
	 */
	public static <R extends mcp.schema.Result> McpResponse<R> result(R result) {
		return new Result<>(result);
	}

	/**
	 * Answer with a stream of the notifications the body sends, then its result.
	 */
	public static <R extends mcp.schema.Result> McpResponse<R> streaming(Body<R> body) {
		return new Streaming<>(body);
	}


	/**
	 * A response that is complete when the handler returns.
	 */
	public static final class Result<R extends mcp.schema.Result> extends McpResponse<R> {

		private final R result;

		private Result(R result) {
			this.result = Objects.requireNonNull(result, "result must not be null");
		}

		/**
		 * Return the result.
		 */
		public R result() {
			return this.result;
		}

	}

	/**
	 * A response produced by a body that runs after the handler returns.
	 */
	public static final class Streaming<R extends mcp.schema.Result> extends McpResponse<R> {

		private final Body<R> body;

		private Streaming(Body<R> body) {
			this.body = Objects.requireNonNull(body, "body must not be null");
		}

		/**
		 * Return the body that produces the response.
		 */
		public Body<R> body() {
			return this.body;
		}

	}


	/**
	 * Produces a streaming response. Runs on the thread of the transport that writes
	 * the response, and calls the notifier from that thread only, since the transport
	 * may not allow writes from other threads. If the client has gone, the next
	 * notification fails.
	 */
	@FunctionalInterface
	public interface Body<R extends mcp.schema.Result> {

		/**
		 * Send any notifications, then return the result.
		 * @param notifier sends notifications to the client
		 * @throws Exception sent to the client as an error that ends the stream, unless
		 * the thread was interrupted or the notifier failed
		 */
		R run(McpNotifier notifier) throws Exception;

	}

}
