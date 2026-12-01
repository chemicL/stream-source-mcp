/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.server;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import io.spring.streamsource.Sink;
import io.spring.streamsource.SinkCompleteException;
import io.spring.streamsource.task.MultiSinkTask;

import mcp.schema.ListenResult;
import mcp.schema.Notification;

/**
 * Sends changes to every client listening through {@code subscriptions/listen}.
 * Register it with {@link McpServer.Builder#subscriptions(McpChangeFeed)}.
 */
public final class McpChangeFeed {

	private final MultiSinkTask<Notification> multiSinkTask;

	private final Sink<Notification> changes;

	private final AtomicInteger listenerCount = new AtomicInteger();

	/**
	 * Create a feed that delivers changes on virtual threads, which requires Java 21+.
	 * @throws IllegalStateException on Java 17, where virtual threads are not available
	 */
	public McpChangeFeed() {
		this(MultiSinkTask.of(List.of()));
	}

	/**
	 * Create a feed that delivers changes on the given executor, which needs a thread
	 * for each open listen stream, and one more.
	 */
	public McpChangeFeed(ExecutorService executor) {
		this(MultiSinkTask.of(List.of(), executor));
	}

	private McpChangeFeed(MultiSinkTask<Notification> multiSinkTask) {
		this.multiSinkTask = multiSinkTask;
		this.changes = multiSinkTask.start();
	}

	/**
	 * Send a change to every open listen stream. This returns once the change is
	 * queued, and blocks only while the queue is full. A change is dropped if no
	 * client is listening when it leaves the queue, or if the server has shut down.
	 * @param change the change, such as a {@code ToolsListChangedNotification}
	 * @throws InterruptedException if interrupted while the queue is full
	 */
	public void broadcast(Notification change) throws InterruptedException {
		try {
			this.changes.send(change);
		}
		catch (SinkCompleteException ex) {
			// closed: no stream is left to send the change to
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * Feed a listen stream until sending to it fails, the thread is interrupted, or
	 * the feed is closed.
	 */
	ListenResult listen(McpNotifier notifier) throws InterruptedException {
		NotifierSink listener = new NotifierSink(notifier);
		this.multiSinkTask.registerListener(listener);
		this.listenerCount.incrementAndGet();
		try {
			listener.awaitCompletion();
			return new ListenResult();
		}
		finally {
			this.listenerCount.decrementAndGet();
			this.multiSinkTask.unregisterListener(listener);
		}
	}

	/**
	 * Return the number of open listen streams, each of which receives every change
	 * broadcast from now on.
	 */
	int listenerCount() {
		return this.listenerCount.get();
	}

	/**
	 * Send the changes already broadcast, then end every open listen stream, and any
	 * opened later, with a result.
	 */
	void close() {
		this.changes.complete();
	}


	/**
	 * Adapts the notifier of one listen stream to a {@code MultiSinkTask} listener,
	 * and ends the stream when {@code MultiSinkTask} completes the listener.
	 */
	private static final class NotifierSink implements Sink<Notification> {

		private final McpNotifier notifier;

		private final CountDownLatch completion = new CountDownLatch(1);

		NotifierSink(McpNotifier notifier) {
			this.notifier = notifier;
		}

		@Override
		public void send(Notification item) throws IOException, InterruptedException {
			this.notifier.notify(item);
		}

		@Override
		public void complete() {
			this.completion.countDown();
		}

		@Override
		public void completeExceptionally(Throwable cause) {
			// A send to this stream failed, which means its client has gone, so there
			// is no one to report the cause to.
			this.completion.countDown();
		}

		void awaitCompletion() throws InterruptedException {
			this.completion.await();
		}

	}

}
