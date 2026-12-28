package com.example.evergreenschool.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HexFormat;

public final class ClientAddress {

    private ClientAddress() {
    }

    /**
     * The key to count an IP address under. One IPv6 customer owns at least a /64
     * network and could use a new address for every call, so the network counts.
     *
     * @param ipAddress from request.getRemoteAddr(), never read from a header here
     */
    public static String key(String ipAddress) {

        if (ipAddress == null || !ipAddress.contains(":")) {
            return String.valueOf(ipAddress);
        }

        try {

            // With a colon in it, this never asks a DNS server
            byte[] address = InetAddress.getByName(ipAddress).getAddress();

            return address.length == 16
                    ? HexFormat.of().formatHex(Arrays.copyOf(address, 8)) + "/64"
                    : ipAddress;

        } catch (UnknownHostException ex) {
            return ipAddress;
        }
    }
}
