# Overview

This project sketches an MCP client and server in imperative style, on top of *stream-source*.
It assumes little knowledge of either, and introduces both briefly below.

The key building blocks are:

- [Messages](#messages): requests, results, notifications and errors, as plain Java objects.
- [Server](#server): dispatches each request to a feature, which answers with a result or a stream.
- [Change Feed](#change-feed): broadcasts changes to every client that listens for them.
- [Client](#client): sends each request and blocks until it is answered.
- [Notifications During a Call](#notifications-during-a-call): how a call passes progress and similar notifications to the caller.
- [Cancellation](#cancellation): how a request is stopped from either side.

For the reasons behind some of the choices, see [FAQ.md](FAQ.md).


## MCP in Brief

In MCP, a client sends a request to a server, and the server answers it.
Each request names a method, such as `tools/list` to list the tools of the server, or `tools/call` to call one of them.

An answer takes one of two forms:

- **Request/response**: a single result or error.
  Over HTTP, this is a plain `application/json` response.
- **Request/stream**: notifications, such as progress, followed by a result or error.
  Over HTTP, this is a `text/event-stream` response (Server-Sent Events).

The 2026-07-28 revision of MCP is stateless.
There is no session between client and server, and each request is answered on its own.
A client that wants to know when something changes on the server sends a `subscriptions/listen` request.
Its answer is a long-lived stream of change notifications, which ends with a result only when the server shuts down.


## stream-source in Brief

*stream-source* is a small library to stream data in imperative style.
Its [DESIGN.md](https://github.com/spring-projects-experimental/stream-source/blob/main/DESIGN.md) covers it in full.
This project uses four of its building blocks:

- `Source`: a consumer receives items in a loop with `receiveNext()` and `next()`, and closes it when done.
- `Sink`: a producer sends items with `send()`, and ends with `complete()`.
  `send()` blocks while the consumer is behind, which is the backpressure between the two.
- `Producer`: code that sends items to a `Sink` it is given, on the calling thread.
- `MultiSinkTask`: passes every item sent to it to any number of listeners, concurrently.

```java
try (Source<String> source = ...) {
    while (source.receiveNext()) {
        String item = source.next();
        // process item
    }
}
```

On Java 21+, *stream-source* runs its tasks on virtual threads by default.
A thread that blocks to wait for an item is cheap, so there is no need for callbacks to avoid blocking.


# Messages

The classes in [mcp.schema](src/main/java/mcp/schema) model what client and server exchange.

- `Request`: the parameters of a request, such as `CallToolRequest`.
- `Result`: what a request answers with, such as `CallToolResult`.
- `Notification`: what the server sends before the result, such as `ProgressNotification`.
- `McpError`: a JSON-RPC error, with a code and a message.

`Result`, `Notification` and `McpError` are all an `McpMessage`, the type of item in a stream.
A request together with its method is an [McpRequest](src/main/java/mcp/McpRequest.java).

Each class has only a few fields, enough to show how they are used.
They are classes rather than records, so that fields can be added as the protocol grows.
There is no JSON: a transport passes the objects as they are.


# Server

[McpServer](src/main/java/mcp/server/McpServer.java) answers each request on its own, with no session.
It looks up the [McpFeature](src/main/java/mcp/server/McpFeature.java) registered for the method of the request, and calls it on the calling thread, which is the thread of the transport.

[ToolsFeature](src/main/java/mcp/server/ToolsFeature.java) serves `tools/list` and `tools/call` for a fixed set of [McpTool](src/main/java/mcp/server/McpTool.java)s.
Each tool has a name and a handler.
Other methods can be served by implementing `McpFeature`.

```java
McpServer server = McpServer.builder()
	.feature(ToolsFeature.of(
		McpTool.of("echo", request -> McpResponse.result(new CallToolResult("echo")))))
	.build();

McpTransportResponse response = server.handle(request);
```

The transport sends the [McpTransportResponse](src/main/java/mcp/server/McpTransportResponse.java) to the client.
It is a single result, a single error, or a stream that the transport writes to a `Sink` of its own.


## Responses

A handler answers in one of two ways, through [McpResponse](src/main/java/mcp/server/McpResponse.java):

- `McpResponse.result(...)`: a single result, for request/response.
- `McpResponse.streaming(body)`: a body that sends notifications and returns the result, for request/stream.

```java
McpTool.of("slow", request -> McpResponse.streaming(notifier -> {
	notifier.notify(new ProgressNotification(1, 2.0, "halfway"));
	return new CallToolResult("done");
}));
```

A streaming body is plain imperative code.
It calls `notify()` for each notification and returns the result at the end.

`handle()` returns before the body runs, so the transport knows whether to answer with `application/json` or `text/event-stream` before anything is sent.
The transport then calls `writeTo(sink)` on the same thread, with a `Sink` that writes each message to the connection.
The body runs inside that call, and each `notify()` is a `send()` to the transport's `Sink`.

```
  Transport thread
┌─────────────────────────────────────────────────────────────┐
│ response = server.handle(request)                           │
│ response.writeTo(sink)                                      │
│   body: notifier.notify(...)  ──▶  sink.send(notification)  │
│   body: return result         ──▶  sink.send(result)        │
│   sink.complete()                                           │
└─────────────────────────────────────────────────────────────┘
```

This gives the server the properties it needs, without a reactive type:

- `notify()` blocks while the client is behind, because writing to the connection blocks, and that holds back the body.
- When the client has gone, the next `notify()` fails with the transport's `IOException`, which stops the body.
- A request takes one thread from start to end, so context bound to that thread is there for the body.
- A body may run as long as it needs, on a virtual thread if the transport answers on one.


## Errors

A handler fails by throwing.
An `McpException` answers with its error.
Any other exception answers with an internal error that carries its message.

Once a stream has started, the client has received notifications already, and the error can only be sent within the stream.
It is then the last message of the stream, in place of the result.


# Change Feed

A client that listens with `subscriptions/listen` keeps its stream open, and expects to receive every change from then on.
Several clients may listen at the same time, and each may read at its own pace.

[McpChangeFeed](src/main/java/mcp/server/McpChangeFeed.java) is the mechanism for this.
The application registers it with the server, and calls `broadcast()` for each change.

```java
McpChangeFeed changes = new McpChangeFeed();
McpServer server = McpServer.builder().subscriptions(changes).build();

changes.broadcast(new ToolsListChangedNotification());
```

Every open listen stream is a listener of a `MultiSinkTask`.
`broadcast()` puts the change in its queue and returns.
A fan-out task takes each change from the queue and sends it to all listen streams concurrently.
The transport thread of each listen stream waits inside `writeTo()` until the stream ends, while the fan-out task sends to its `Sink`.

So the response of a listen stream is written by the threads of the fan-out task, not by the request thread.
A servlet container allows that only in async mode, so a servlet transport calls `startAsync()` for a `subscriptions/listen` request before `writeTo()`, and completes the async context when `writeTo()` returns.
Async mode does not change the thread, so this costs nothing.

A listen stream also holds the thread that calls `writeTo()` for as long as it is open.
On virtual threads, that is cheap.
A servlet container that runs requests on platform threads ties up one of them for every listening client.
Its transport can call `writeTo()` on a dedicated virtual thread instead, which frees the container thread.

```
  Application        MultiSinkTask                                   Listen streams
┌──────────────┐      ┌──────────┐      ┌────────────────────────┐      ┌──────────┐
│ broadcast()  │ ───▶ │  Queue   │ ───▶ │ fan-out task sends to  │ ───▶ │ client 1 │
│              │      │          │      │ all listen streams     │ ───▶ │ client 2 │
└──────────────┘      └──────────┘      └────────────────────────┘      └──────────┘
```

The application is decoupled from the clients:

- `broadcast()` blocks only while the queue is full.
- A change is dropped if no client is listening when it leaves the queue.
  The queue does not fill up while nobody listens, and a client that listens later receives the changes from then on.

On shutdown, `McpServer.closeGracefully()` closes the feed.
The changes already in the queue are delivered, and then every listen stream ends with a result.
A client that listens after that receives the result at once.


# Client

[McpClient](src/main/java/mcp/client/McpClient.java) has one method per kind of request: `tools().list()`, `tool(name).call()` and `listen().open()`.
A call blocks the calling thread until the server answers, and returns the result.

```java
McpClient client = McpClient.builder(transport).build();

CallToolResult result = client.tool("echo")
	.arguments(Map.of("text", "hi"))
	.call();
```

A failure is an exception:

- `McpException`: the server answered with an error.
- `McpInvalidResultException`: the server answered with a result that is not valid for the method.
- `IOException`: the transport failed, or the answer ended without a result.

The [McpClientTransport](src/main/java/mcp/client/McpClientTransport.java) sends a request, and returns its answer as a `Source` of messages.
The client reads that `Source` on the calling thread, until it receives a result or an error.

```
  Calling thread                                    Transport
┌──────────────────────────────────┐      ┌───────────────────────────┐
│ client.tool("echo").call()       │ ───▶ │ exchange(request)         │
│   while (receiveNext())          │ ◀─── │ returns Source of answers │
│     notification: to listener    │      └───────────────────────────┘
│     result: return it            │
│     error: throw it              │
└──────────────────────────────────┘
```


## Listening for Changes

`listen().open()` returns the stream of changes itself, as a `Source` of notifications.
For `subscriptions/listen`, the notifications are what the client is after.
The result at the end only means that the server has shut down, so it ends the loop.

```java
try (Source<Notification> changes = client.listen().open()) {
	while (changes.receiveNext()) {
		Notification change = changes.next();
		// refresh the list of tools
	}
}
```


# Notifications During a Call

A tool call may send notifications before its result, such as progress.
The call returns only the result, so the caller sets a [NotificationListener](src/main/java/mcp/client/NotificationListener.java) to receive the notifications.

```java
CallToolResult result = client.tool("slow")
	.notifications(notification -> show(notification))
	.call();
```

*stream-source* prefers a loop that the caller owns over callbacks.
What it argues against is a callback that takes over control flow: completion and errors delivered as further callbacks, no stack to throw to, and no backpressure when the callback is asynchronous.
The listener avoids each of these:

- It runs on the calling thread, between two reads of the answer.
- It receives notifications only.
  Completion is the return value of the call, and failure is an exception.
- It may block, which holds back the server through the stream.
- It may throw, which stops the call, cancels the request, and rethrows the exception to the caller.
  A checked exception other than `IOException` and `InterruptedException` is wrapped in a `NotificationListenerException`.

The cost of the backpressure is that a slow listener also slows down the handler on the server.


# Cancellation

On the server, a stream stops when sending to its client fails.
A servlet container, for example, does not interrupt the request thread when the client disconnects, and notices only when a write to the connection fails.
A streaming body then gets an `IOException` from its next `notify()`, and a listen stream ends at the next change sent to it.
Until then, a body that sends nothing keeps running, and a listen stream whose client has gone keeps its thread until the next change.

A transport that learns of a disconnect in another way may interrupt the thread that writes the stream.
An interrupt is cooperative: the body stops at the next blocking call that responds to it, such as `notify()`.

On the client, a request is cancelled by closing the `Source` of its answer.
A network transport would carry the cancellation across by closing the connection.

The client closes the `Source` whenever it stops reading, which happens in three cases:

- The call returns or throws, including when the listener throws.
- The calling thread is interrupted while it waits for the answer.
- The caller closes a listen stream, for example by leaving its `try` block.

So a call is cancelled by interrupting the thread that made it, as with any other blocking call in Java.
How an interrupt takes effect on blocking I/O is covered in *stream-source*'s [CANCELLATION.md](https://github.com/spring-projects-experimental/stream-source/blob/main/CANCELLATION.md).


# Mapping to the MCP Java SDK

The API follows the shape of the `io.modelcontextprotocol.modern` packages of the MCP Java SDK 2.2.0.

| Here | MCP Java SDK 2.2.0 (`io.modelcontextprotocol.modern`) |
|---|---|
| `mcp.schema` classes, `McpError` | `McpSchema` |
| `McpMethods` | `McpSchema.METHOD_*` constants |
| `McpServer`, `McpServer.Builder.feature`, `subscriptions` | `server.McpServer`, `McpServer.Builder.feature`, `subscriptions` |
| `McpFeature` | `server.McpFeature` |
| `ToolsFeature.of(McpTool...)` | `feature.ToolsFeature.ofSync(McpSyncToolRepository)` |
| `McpTool.of(name, handler)` | `feature.McpSyncTool.of(tool, handler)` |
| `McpChangeFeed.broadcast` | `feature.McpChangeFeed.broadcast` |
| `McpResponse.result` / `streaming` | `server.McpSyncResponse.result` / `streaming` |
| `McpNotifier` | `server.McpSyncNotifier` |
| `McpTransportResponse.Streaming.writeTo(Sink)` | `server.McpTransportResponse` with a `Flux` |
| `McpClient.builder`, `McpClient` | `client.McpClient.sync`, `client.McpSyncClient` |
| `tools().list()`, `tool(name).arguments(...).call()` | the same on `McpSyncClient` |
| `notifications(NotificationListener)` on a request | `progress(Consumer<ProgressParams>)` on a request |
| `listen().open()` returning a `Source` | `listen().open(listener)` returning a `Listening` handle |
| `McpClientTransport.exchange` returning a `Source` | `client.transport.McpClientTransport.exchange` returning a `Flux` |
