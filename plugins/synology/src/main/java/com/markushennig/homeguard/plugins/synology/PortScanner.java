package com.markushennig.homeguard.plugins.synology;

import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Collection;
import java.util.SortedSet;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/** TCP connect scan: opens a connection and closes it at once, without sending data. Needs no raw sockets. */
@Singleton
public class PortScanner {

    static final int TIMEOUT_MS = 800;
    /** 10000 filtered ports take about 10000 / 256 * 0.8 s = 31 s, below the 60 s check timeout. */
    private static final int PARALLEL = 256;

    public SortedSet<Integer> open(String host, Collection<Integer> ports) throws InterruptedException {
        var open = new ConcurrentSkipListSet<Integer>();
        var slots = new Semaphore(PARALLEL);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int port : ports) {
                try {
                    slots.acquire();
                } catch (InterruptedException e) {
                    executor.shutdownNow();
                    throw e;
                }
                executor.submit(() -> {
                    try (Socket socket = new Socket()) {
                        socket.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
                        open.add(port);
                    } catch (IOException e) {
                        // closed or filtered
                    } finally {
                        slots.release();
                    }
                });
            }
        }
        return open;
    }
}
