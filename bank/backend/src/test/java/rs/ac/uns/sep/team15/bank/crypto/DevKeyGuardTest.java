package rs.ac.uns.sep.team15.bank.crypto;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;
import rs.ac.uns.sep.team15.bank.crypto.guard.DevKeyGuard;

class DevKeyGuardTest {

    private static CryptoProperties devKeys() {
        String[] keys = DevKeyGuard.KNOWN_DEV_KEYS.toArray(new String[0]);
        return new CryptoProperties(keys[0], keys[1], keys[2], keys[3], keys[4], keys[5], keys[6]);
    }

    private static MockEnvironment profile(String name) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(name);
        return environment;
    }

    @Test
    void devKeysAreAllowedInDevAndTestProfiles() {
        assertDoesNotThrow(() -> new DevKeyGuard(devKeys(), profile("dev")));
        assertDoesNotThrow(() -> new DevKeyGuard(devKeys(), profile("test")));
    }

    @Test
    void devKeysAreRejectedInAnyOtherProfile() {
        assertThrows(IllegalStateException.class, () -> new DevKeyGuard(devKeys(), profile("prod")));
        assertThrows(IllegalStateException.class, () -> new DevKeyGuard(devKeys(), new MockEnvironment()));
    }

    @Test
    void oneDevKeyAmongRealOnesIsEnoughToReject() {
        CryptoProperties mixed = new CryptoProperties(
                CryptoTestKeys.key(1), CryptoTestKeys.key(2), CryptoTestKeys.key(3), CryptoTestKeys.key(4),
                CryptoTestKeys.key(5), CryptoTestKeys.key(6), DevKeyGuard.KNOWN_DEV_KEYS.iterator().next());
        assertThrows(IllegalStateException.class, () -> new DevKeyGuard(mixed, profile("prod")));
    }

    @Test
    void realKeysAreAcceptedEverywhere() {
        assertDoesNotThrow(() -> new DevKeyGuard(CryptoTestKeys.properties(), profile("prod")));
    }
}