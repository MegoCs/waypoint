package io.github.megocs.waypoint.agent;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * An LLM that does what the test tells it to. Replies are queued per response type and used once,
 * in order; when none are queued for a type, the standing reply is given, which is a connection
 * failure unless the test says otherwise. Thread-safe, because the gateway calls it from its own
 * threads.
 */
public final class ScriptedLlmClient implements LlmClient {

  /** One call as it arrived. */
  public record Call(Prompt prompt, Class<?> responseType) {}

  private static final Function<Prompt, Object> UNREACHABLE =
      failure(new LlmException(LlmException.Kind.CONNECTION, "Nothing scripted"));

  private final Map<Class<?>, Queue<Function<Prompt, Object>>> queued = new ConcurrentHashMap<>();
  private final List<Call> calls = new CopyOnWriteArrayList<>();
  private final CountDownLatch interrupted = new CountDownLatch(1);
  private volatile Function<Prompt, Object> standingReply = UNREACHABLE;
  private volatile @Nullable Runnable probe;
  private volatile boolean configured = true;

  /** Queues an answer for calls that ask for its type. */
  public ScriptedLlmClient answer(Object answer) {
    return answer(answer.getClass(), prompt -> answer);
  }

  /** Queues an answer that is worked out from the prompt. */
  public ScriptedLlmClient answer(Class<?> responseType, Function<Prompt, Object> reply) {
    Queue<Function<Prompt, Object>> replies =
        queued.computeIfAbsent(responseType, type -> new ArrayDeque<>());
    synchronized (replies) {
      replies.add(reply);
    }
    return this;
  }

  /** Queues a failure for calls that ask for {@code responseType}. */
  public ScriptedLlmClient fail(Class<?> responseType, RuntimeException failure) {
    return answer(responseType, failure(failure));
  }

  /** Makes every call without a queued reply fail this way. */
  public ScriptedLlmClient alwaysFail(LlmException.Kind kind) {
    standingReply = failure(new LlmException(kind, "Scripted " + kind));
    return this;
  }

  /** Queues a call that blocks until it is interrupted; see {@link #awaitInterruption}. */
  public ScriptedLlmClient hang(Class<?> responseType) {
    return answer(
        responseType,
        prompt -> {
          try {
            Thread.sleep(Duration.ofMinutes(1));
          } catch (InterruptedException e) {
            interrupted.countDown();
          }
          throw new LlmException(LlmException.Kind.CONNECTION, "Hung up");
        });
  }

  /** Runs during every call, while the caller is waiting for the answer. */
  public ScriptedLlmClient during(Runnable probe) {
    this.probe = probe;
    return this;
  }

  public ScriptedLlmClient unconfigured() {
    configured = false;
    return this;
  }

  /** Forgets every script and every recorded call. */
  public void reset() {
    queued.clear();
    calls.clear();
    standingReply = UNREACHABLE;
    probe = null;
    configured = true;
  }

  public List<Call> calls() {
    return List.copyOf(calls);
  }

  public Prompt lastPrompt() {
    return calls.getLast().prompt();
  }

  /** Whether a hanging call was interrupted, waiting briefly for that to happen. */
  boolean awaitInterruption() throws InterruptedException {
    return interrupted.await(5, TimeUnit.SECONDS);
  }

  @Override
  public <T> T complete(Prompt prompt, Class<T> responseType) {
    calls.add(new Call(prompt, responseType));
    Runnable currentProbe = probe;
    if (currentProbe != null) {
      currentProbe.run();
    }
    return responseType.cast(nextReply(responseType).apply(prompt));
  }

  private Function<Prompt, Object> nextReply(Class<?> responseType) {
    Queue<Function<Prompt, Object>> replies = queued.get(responseType);
    if (replies == null) {
      return standingReply;
    }
    synchronized (replies) {
      Function<Prompt, Object> next = replies.poll();
      return next == null ? standingReply : next;
    }
  }

  private static Function<Prompt, Object> failure(RuntimeException failure) {
    return prompt -> {
      throw failure;
    };
  }

  @Override
  public boolean isConfigured() {
    return configured;
  }

  @Override
  public String model() {
    return "scripted";
  }
}
