/*
 * Copyright 2026-present the original author or authors.
 */

package mcp.schema;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * {@code notifications/progress}: how far a request has got.
 */
public final class ProgressNotification implements Notification {

	private final double progress;

	private final @Nullable Double total;

	private final @Nullable String message;

	/**
	 * Create a notification of the progress so far, with no total or message.
	 */
	public ProgressNotification(double progress) {
		this(progress, null, null);
	}

	/**
	 * Create a notification of the progress so far.
	 * @param progress the progress so far, which increases with each notification
	 * @param total the progress at completion, if known
	 * @param message a description of the progress, if any
	 */
	public ProgressNotification(double progress, @Nullable Double total, @Nullable String message) {
		this.progress = progress;
		this.total = total;
		this.message = message;
	}

	/**
	 * Return the progress so far.
	 */
	public double progress() {
		return this.progress;
	}

	/**
	 * Return the progress at completion, or {@code null} if it is not known.
	 */
	public @Nullable Double total() {
		return this.total;
	}

	/**
	 * Return a description of the progress, or {@code null} if there is none.
	 */
	public @Nullable String message() {
		return this.message;
	}

	@Override
	public boolean equals(Object other) {
		return (other instanceof ProgressNotification that && this.progress == that.progress &&
				Objects.equals(this.total, that.total) && Objects.equals(this.message, that.message));
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.progress, this.total, this.message);
	}

	@Override
	public String toString() {
		return "ProgressNotification[progress=" + this.progress + ", total=" + this.total +
				", message=" + this.message + "]";
	}

}
