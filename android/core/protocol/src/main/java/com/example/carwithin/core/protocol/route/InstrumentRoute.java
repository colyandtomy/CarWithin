package com.example.carwithin.core.protocol.route;

import android.net.Network;
import com.example.carwithin.core.model.connection.PeerTarget;
import java.net.Inet4Address;

/** Resolved network route to the instrument, produced by either Wi-Fi Direct or instrument hotspot. */
public record InstrumentRoute(PeerTarget target, String iface, Inet4Address local, Inet4Address remote, Network network) {}
