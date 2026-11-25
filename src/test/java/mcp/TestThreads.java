/*
 * Copyright 2026-present the original author or authors.
 */

package mcp;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.jspecify.annotations.Nullable;

import io.spring.streamsource.task.Producer;
import io.spring.streamsource.task.SourceTask;

import mcp.server.McpChangeFeed;
import mcp.server.McpServer;

/**
 * Creates the server, change feed and source tasks for tests: with the default
 * virtual threads on Java 21+, and with a cached thread pool on Java 17.
 */
public final class TestThreads {

	private static final @Nullable ExecutorService EXECUTOR =
			(Runtime.version().feature() < 21 ? Executors.newCachedThreadPool() : null);

	private TestThreads() {
	}

	public static McpServer.Builder serverBuilder() {
		McpServer.Builder builder = McpServer.builder();
		return (EXECUTOR != null ? builder.executor(EXECUTOR) : builder);
	}

	public static McpChangeFeed changeFeed() {
		return (EXECUTOR != null ? new McpChangeFeed(EXECUTOR) : new McpChangeFeed());
	}

	public static <T> SourceTask<T> sourceTask(Producer<T> producer) {
		return (EXECUTOR != null ? SourceTask.fromProducer(producer, EXECUTOR) : SourceTask.fromProducer(producer));
	}

}
