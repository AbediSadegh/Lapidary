package dev.lapidary.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds hosted games on the local network with UDP broadcast. A client broadcasts a query and
 * every host answers with its TCP port, name and number of open seats.
 */
public final class LanDiscovery {

    private static final Logger LOG = Logger.getLogger(LanDiscovery.class.getName());
    private static final String QUERY = "LAPIDARY-DISCOVER " + Protocol.VERSION;
    private static final String ANSWER = "LAPIDARY-HOST";

    /** A game found on the network. */
    public record HostInfo(String address, int port, String hostName, int openSeats) {
    }

    /** What a host advertises right now. */
    public record Advertisement(String hostName, int openSeats) {
    }

    private LanDiscovery() {
    }

    /**
     * Answers discovery queries until closed. Returns a no-op responder when the discovery port
     * is unavailable, for example because another game is hosted on this machine; players can
     * still join by typing the address.
     */
    public static AutoCloseable respond(int discoveryPort, int tcpPort, Supplier<Advertisement> advert) {
        DatagramSocket socket;
        try {
            socket = new DatagramSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(discoveryPort));
        } catch (SocketException e) {
            LOG.log(Level.WARNING, "LAN discovery unavailable: " + e.getMessage());
            return () -> { };
        }
        Thread.ofVirtual().name("lapidary-discovery").start(() -> {
            byte[] buffer = new byte[512];
            while (!socket.isClosed()) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                    if (text.equals(QUERY)) {
                        Advertisement ad = advert.get();
                        byte[] reply = String.join(" ", ANSWER, Integer.toString(tcpPort),
                                        Protocol.encodeText(ad.hostName()), Integer.toString(ad.openSeats()))
                                .getBytes(StandardCharsets.UTF_8);
                        socket.send(new DatagramPacket(reply, reply.length, packet.getSocketAddress()));
                    }
                } catch (IOException e) {
                    if (!socket.isClosed()) {
                        LOG.log(Level.FINE, "Discovery responder error", e);
                    }
                }
            }
        });
        return socket::close;
    }

    /** Broadcasts a query and collects answers for {@code wait}. */
    public static List<HostInfo> discover(int discoveryPort, Duration wait) throws IOException {
        Map<String, HostInfo> found = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            byte[] query = QUERY.getBytes(StandardCharsets.UTF_8);
            for (InetAddress target : broadcastTargets()) {
                try {
                    socket.send(new DatagramPacket(query, query.length, target, discoveryPort));
                } catch (IOException e) {
                    LOG.log(Level.FINE, "Could not broadcast to " + target, e);
                }
            }
            long deadline = System.nanoTime() + wait.toNanos();
            byte[] buffer = new byte[512];
            while (true) {
                long remainingMillis = (deadline - System.nanoTime()) / 1_000_000;
                if (remainingMillis <= 0) {
                    break;
                }
                socket.setSoTimeout((int) Math.max(1, remainingMillis));
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException e) {
                    break;
                }
                parseAnswer(packet).ifPresent(h -> found.put(h.address() + ":" + h.port(), h));
            }
        }
        return List.copyOf(found.values());
    }

    private static Optional<HostInfo> parseAnswer(DatagramPacket packet) {
        String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
        String[] parts = text.split(" ");
        if (parts.length != 4 || !parts[0].equals(ANSWER)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new HostInfo(packet.getAddress().getHostAddress(),
                    Integer.parseInt(parts[1]), Protocol.decodeText(parts[2]), Integer.parseInt(parts[3])));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Set<InetAddress> broadcastTargets() throws SocketException {
        Set<InetAddress> targets = new LinkedHashSet<>();
        targets.add(InetAddress.getLoopbackAddress());
        try {
            targets.add(InetAddress.getByName("255.255.255.255"));
        } catch (IOException e) {
            LOG.log(Level.FINE, "No limited broadcast address", e);
        }
        List<NetworkInterface> interfaces = new ArrayList<>(Collections.list(NetworkInterface.getNetworkInterfaces()));
        for (NetworkInterface nic : interfaces) {
            if (!nic.isUp()) {
                continue;
            }
            for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                if (address.getBroadcast() != null) {
                    targets.add(address.getBroadcast());
                }
            }
        }
        return targets;
    }
}
