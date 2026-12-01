# FAQ

- [Why is there only one, blocking variant of each type?](#why-is-there-only-one-blocking-variant-of-each-type)
- [Does a blocking server scale?](#does-a-blocking-server-scale)
- [Why does a call take a listener instead of returning a Source?](#why-does-a-call-take-a-listener-instead-of-returning-a-source)
- [Why are the message types not sealed?](#why-are-the-message-types-not-sealed)


### Why is there only one, blocking variant of each type?

The MCP Java SDK builds its API on Reactor, and offers a synchronous variant on top.
Every type that users see comes twice, once for each style.

With *stream-source*, blocking code can stream, with backpressure and cancellation.
That covers what the reactive variant is there for in this API, so one variant is enough.
Where a reactive `Publisher` is still needed, *stream-source* has adapters in both directions.

### Does a blocking server scale?

On virtual threads, yes.
A virtual thread that blocks gives up its carrier thread, so a server can keep one thread per open stream without tying up operating system threads.

The transport decides which thread calls `McpServer.handle()`, and the body of a streaming answer runs on that thread too.
A transport that answers on virtual threads gets this benefit for request/response and request/stream alike.
*stream-source* also runs its tasks on virtual threads by default on Java 21+, and that includes the delivery to listen streams here.

### Why does a call take a listener instead of returning a `Source`?

A `Source` has items but no final value.
It could carry the notifications of a call, but not its result, which is what the caller is after.
So a call returns its result, and passes the notifications along to a listener on the same thread.

This choice also fits multi round-trip requests (MRTR), which MCP uses when a server needs input from the client to finish a request.
Such a server answers with an `InputRequiredResult` that says what it needs, such as a confirmation from the user.
The client gathers the answers and sends the request again with them, as a new round.
This repeats until the server answers with the final result.

In the MCP Java SDK, `call()` runs this loop of rounds internally and returns the final result, and `callOnce()` sends a single round.
Here, rounds are not modelled yet, and `call()` sends a single round, to keep the sketch simple.
The API already has the shape that rounds need, though.
`call()` returns only the final result, and the listener receives notifications as they arrive, whichever round they belong to.
Adding rounds changes what `call()` does internally, not how it is used.

For `subscriptions/listen` it is the other way around.
The notifications are the content, and the result only marks the end, so `listen().open()` returns a `Source`.
