package dev.mapleclient.core.server;

import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Hashtable;

/** Finds the machine behind an address as the game does: the SRV record first when the address has no port of its own, then the host itself. */
final class GameResolver implements ServerCountries.Resolver {
    private final String nameServer;

    /** With the name servers of the computer. */
    GameResolver() { this("dns:"); }

    GameResolver(String nameServer) { this.nameServer = nameServer; }

    @Override public InetAddress resolve(ServerAddress address) throws UnknownHostException {
        return InetAddress.getByName(address.port == ServerAddress.DEFAULT_PORT && !isNumeric(address.host) ? target(address.host) : address.host);
    }

    static boolean isNumeric(String host) {
        if (host.indexOf(':') >= 0) return true;
        for (int i = 0; i < host.length(); i++) if (host.charAt(i) != '.' && (host.charAt(i) < '0' || host.charAt(i) > '9')) return false;
        return true;
    }

    String target(String host) {
        Hashtable<String, String> options = new Hashtable<String, String>();
        options.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        options.put("java.naming.provider.url", nameServer);
        options.put("com.sun.jndi.dns.timeout.initial", "2000");
        options.put("com.sun.jndi.dns.timeout.retries", "2");
        try {
            DirContext dns = new InitialDirContext(options);
            try {
                Attribute records = dns.getAttributes("_minecraft._tcp." + host, new String[] {"SRV"}).get("srv");
                String found = records == null ? null : target(String.valueOf(records.get()), host);
                return found == null ? host : found;
            } finally {
                dns.close();
            }
        } catch (NamingException none) {
            return host;
        }
    }

    /** An SRV record is "priority weight port target.". */
    static String target(String record, String host) {
        String[] part = record.trim().split("\\s+");
        ServerAddress target = part.length == 4 ? ServerAddress.parse(part[3]) : null;
        return target == null ? host : target.host;
    }
}
