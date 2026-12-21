package de.rayzs.pat.plugin.system.subargument;

import de.rayzs.pat.plugin.system.subargument.argument.Arguments;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ArgumentCacheTest {

    @Test
    void identicalInputsReuseImmutableSnapshotWithoutRebuild() {
        final ArgumentCache cache = new ArgumentCache();
        final UUID uuid = UUID.randomUUID();
        final AtomicInteger builds = new AtomicInteger();

        final Arguments first = cache.getOrBuild(
                uuid,
                Set.of("help 1", "spawn 2"),
                Set.of("help 1", "spawn 2"),
                Set.of("group 3"),
                false,
                false,
                () -> {
                    builds.incrementAndGet();
                    return new Arguments();
                }
        );
        final Arguments second = cache.getOrBuild(
                uuid,
                Set.of("spawn 2", "help 1"),
                Set.of("spawn 2", "help 1"),
                Set.of("group 3"),
                false,
                false,
                () -> {
                    builds.incrementAndGet();
                    return new Arguments();
                }
        );

        assertSame(first, second);
        assertEquals(1, builds.get());
        assertEquals(1, cache.size());
    }

    @Test
    void changedCacheKeyRebuildsSnapshot() {
        final ArgumentCache cache = new ArgumentCache();
        final UUID uuid = UUID.randomUUID();
        final AtomicInteger builds = new AtomicInteger();

        final Arguments base = build(cache, uuid, Set.of("a 1"), Set.of("a 1"), Set.of(), false, false, builds);
        final Arguments commandsChanged = build(cache, uuid, Set.of("b 1"), Set.of("a 1"), Set.of(), false, false, builds);
        final Arguments serverChanged = build(cache, uuid, Set.of("a 1"), Set.of("c 1"), Set.of(), false, false, builds);
        final Arguments groupChanged = build(cache, uuid, Set.of("a 1"), Set.of("a 1"), Set.of("g 1"), false, false, builds);
        final Arguments turnChanged = build(cache, uuid, Set.of("a 1"), Set.of("a 1"), Set.of("g 1"), true, false, builds);
        final Arguments proxyChanged = build(cache, uuid, Set.of("a 1"), Set.of("a 1"), Set.of("g 1"), true, true, builds);

        assertNotSame(base, commandsChanged);
        assertNotSame(commandsChanged, serverChanged);
        assertNotSame(serverChanged, groupChanged);
        assertNotSame(groupChanged, turnChanged);
        assertNotSame(turnChanged, proxyChanged);
        assertEquals(6, builds.get());
    }

    @Test
    void inputSetsAreSnapshottedBeforeCaching() {
        final ArgumentCache cache = new ArgumentCache();
        final UUID uuid = UUID.randomUUID();
        final AtomicInteger builds = new AtomicInteger();
        final HashSet<String> mutable = new HashSet<>(Set.of("help 1"));

        final Arguments first = cache.getOrBuild(
                uuid,
                mutable,
                Set.of(),
                Set.of(),
                false,
                false,
                () -> {
                    builds.incrementAndGet();
                    return new Arguments();
                }
        );
        mutable.add("injected 1");

        final Arguments second = cache.getOrBuild(
                uuid,
                Set.of("help 1"),
                Set.of(),
                Set.of(),
                false,
                false,
                () -> {
                    builds.incrementAndGet();
                    return new Arguments();
                }
        );

        assertSame(first, second);
        assertEquals(1, builds.get());
    }

    @Test
    void removeAndClearDropCachedEntries() {
        final ArgumentCache cache = new ArgumentCache();
        final UUID firstId = UUID.randomUUID();
        final UUID secondId = UUID.randomUUID();
        final AtomicInteger builds = new AtomicInteger();

        final Arguments first = build(cache, firstId, Set.of("a 1"), Set.of("a 1"), Set.of(), false, false, builds);
        build(cache, secondId, Set.of("a 1"), Set.of("a 1"), Set.of(), false, false, builds);
        assertEquals(2, cache.size());

        cache.remove(firstId);
        assertNull(cache.get(firstId));
        assertEquals(1, cache.size());

        cache.clear();
        assertEquals(0, cache.size());
        assertNull(cache.get(secondId));

        final Arguments rebuilt = build(cache, firstId, Set.of("a 1"), Set.of("a 1"), Set.of(), false, false, builds);
        assertNotSame(first, rebuilt);
        assertEquals(3, builds.get());
    }

    @Test
    void concurrentRequestsForSamePlayerBuildOnce() throws Exception {
        final ArgumentCache cache = new ArgumentCache();
        final UUID uuid = UUID.randomUUID();
        final AtomicInteger builds = new AtomicInteger();
        final CountDownLatch start = new CountDownLatch(1);
        final ExecutorService executor = Executors.newFixedThreadPool(4);

        try {
            final java.util.List<Future<Arguments>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return build(cache, uuid, Set.of("help 1"), Set.of("help 1"), Set.of(), false, false, builds);
                }));
            }

            start.countDown();
            final Arguments expected = futures.get(0).get(5, TimeUnit.SECONDS);
            for (Future<Arguments> future : futures) {
                assertSame(expected, future.get(5, TimeUnit.SECONDS));
            }
            assertEquals(1, builds.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private static Arguments build(
            final ArgumentCache cache,
            final UUID uuid,
            final Set<String> commands,
            final Set<String> serverCommands,
            final Set<String> groupCommands,
            final boolean turn,
            final boolean proxy,
            final AtomicInteger builds
    ) {
        return cache.getOrBuild(
                uuid,
                commands,
                serverCommands,
                groupCommands,
                turn,
                proxy,
                () -> {
                    builds.incrementAndGet();
                    return new Arguments();
                }
        );
    }
}
