package dev.mapleclient.core.server;

import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

class CountryTest {
    private static String find(String address) throws Exception { return CountryTable.find(InetAddress.getByName(address).getAddress()); }

    @Test void publicAddressesHaveACountry() throws Exception {
        assertEquals("US", find("8.8.8.8"));
        assertEquals("DE", find("5.9.0.1"));
        assertEquals("CA", find("51.222.1.1"));
        assertEquals("SA", find("78.95.1.1"));
        assertEquals("BR", find("200.147.3.157"));
    }

    @Test void otherAddressesHaveNone() throws Exception {
        for (String none : new String[] {"0.0.0.0", "10.1.2.3", "100.64.0.1", "127.0.0.1", "169.254.1.1", "172.16.0.1", "192.168.1.1", "224.0.0.1", "255.255.255.255", "::1", "2001:4860:4860::8888"})
            assertNull(find(none), none);
    }

    @Test void everyCountryOfTheTableHasAFlagAndAName() throws Exception {
        try (var in = new DataInputStream(CountryTable.class.getResourceAsStream("/assets/maple_core/geo/countries.bin"))) {
            int count = in.read();
            assertTrue(count > 200);
            for (int i = 0; i < count; i++) {
                String code = "" + (char) in.read() + (char) in.read();
                Country country = Country.of(code);
                assertNotNull(country, code);
                assertEquals(country.flagWidth * 3, country.flagHeight * 4, code);
                assertNotEquals(code, country.name);
            }
        }
        assertNull(Country.of("QQ"));
        assertNull(Country.of("../"));
        assertNull(Country.of(null));
    }
}
