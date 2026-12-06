package com.csen503.chat.network;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * NETWORK / LINK LAYER helper.
 *
 * The laptop and the phones join the same Wi-Fi (link layer: 802.11).
 * The router gives every device a private IPv4 address with DHCP (network layer), e.g. 192.168.1.23.
 * Phones find the server by typing that IP + the port: http://192.168.1.23:8080
 *
 * When the server is ready, this class prints every IPv4 address of the laptop,
 * so we know which address to type on the phones.
 * (server.address=0.0.0.0 in application.properties makes the server listen on ALL of them.)
 */
@Component
public class NetworkInfo {

    private static final Logger log = LoggerFactory.getLogger(NetworkInfo.class);

    @Value("${server.port:8080}")
    private int port;

    @EventListener(ApplicationReadyEvent.class)
    public void printAddresses() {
        log.info("==================================================");
        log.info(" Chat server is running. Open one of these on the phones:");
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                // skip adapters that are off, the loopback (127.0.0.1) and virtual adapters
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        log.info("   http://{}:{}    ({})", address.getHostAddress(), port, nic.getDisplayName());
                    }
                }
            }
        } catch (SocketException e) {
            log.warn("Could not list network interfaces: {}", e.getMessage());
        }
        log.info(" Monitoring dashboard: http://<same-ip>:{}/dashboard.html", port);
        log.info("==================================================");
    }
}