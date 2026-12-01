/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.util.Objects;

import io.spring.streamsource.Sink;
import io.spring.streamsource.task.Producer;

import mcp.schema.McpError;
import mcp.schema.McpMessage;

/**
 * How a transport sends the answer to a request: a single {@link Result} or
 * {@link Error}, or a {@link Streaming} sequence of messages.
 */
public abstract class McpTransportResponse {

	private McpTransportResponse() {
	}

	/**
	 * Send a single result.
	 */
	public static McpTransportResponse result(mcp.schema.Result result) {
		return new Result(result);
	}

	/**
	 * Send a single error.
	 */
	public static McpTransportResponse error(McpError error) {
		return new Error(error);
	}

	/**
	 * Send the messages that the producer sends to its sink, which end with a result
	 * or error.
	 */
	public static McpTransportResponse streaming(Producer<McpMessage> producer) {
		return new Streaming(producer);
	}


	/**
	 * A single successful response.
	 */
	public static final class Result extends McpTransportResponse {

		private final mcp.schema.Result result;

		private Result(mcp.schema.Result result) {
			this.result = Objects.requireNonNull(result, "result must not be null");
		}

		/**
		 * Return the result.
		 */
		public mcp.schema.Result result() {
			return this.result;
		}

		@Override
		public boolean equals(Object other) {
			return (other instanceof Result that && this.result.equals(that.result));
		}

		@Override
		public int hashCode() {
			return this.result.hashCode();
		}

		@Override
		public String toString() {
			return "McpTransportResponse.Result[result=" + this.result + "]";
		}

	}

	/**
	 * A single error response.
	 */
	public static final class Error extends McpTransportResponse {

		private final McpError error;

		private Error(McpError error) {
			this.error = Objects.requireNonNull(error, "error must not be null");
		}

		/**
		 * Return the error.
		 */
		public McpError error() {
			return this.error;
		}

		@Override
		public boolean equals(Object other) {
			return (other instanceof Error that && this.error.equals(that.error));
		}

		@Override
		public int hashCode() {
			return this.error.hashCode();
		}

		@Override
		public String toString() {
			return "McpTransportResponse.Error[error=" + this.error + "]";
		}

	}

	/**
	 * Notifications followed by a result or error, which a failure in the stream
	 * also ends with. The stream stops early if sending to the sink fails, such as
	 * when the client has gone, or if the thread that writes it is interrupted.
	 */
	public static final class Streaming extends McpTransportResponse {

		private final Producer<McpMessage> producer;

		private Streaming(Producer<McpMessage> producer) {
			this.producer = Objects.requireNonNull(producer, "producer must not be null");
		}

		/**
		 * Send the messages to the sink on the calling thread, blocking while it
		 * applies backpressure, and complete it: normally after the result or error,
		 * or exceptionally if sending fails or the thread is interrupted, in which
		 * case the thread keeps its interrupt status.
		 */
		public void writeTo(Sink<McpMessage> sink) {
			this.producer.produceAndComplete(sink);
		}

	}

}
