package rs.ac.uns.sep.team15.bank.crypto.guard;

import java.util.List;
import java.util.Set;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import rs.ac.uns.sep.team15.bank.crypto.config.CryptoProperties;


@Component
public class DevKeyGuard {

    public static final Set<String> KNOWN_DEV_KEYS = Set.of(
            "ZGV2LW9ubHktcGFuLWVuY3J5cHQta2V5LTMyYnl0ZXM=",
            "ZGV2LW9ubHktbWVyY2hhbnQta2V5LWVuYy0zMmJ5dGU=",
            "ZGV2LW9ubHktdG90cC1zZWNyZXQtZW5jLTMyYnl0ZSE=",
            "ZGV2LW9ubHktcGFuLWhhc2gta2V5LTMyLWJ5dGVzISE=",
            "ZGV2LW9ubHktY3Z2LWRlcml2ZS1rZXktMzJieXRlcyE=",
            "BgYGBgYGBgYGBgYGBgYGBgYGBgYGBgYGBgYGBgYGBgY=",
            "BwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwcHBwc=",
            "CAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAg=");

    public DevKeyGuard(CryptoProperties properties, Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("dev", "test"))) {
            return;
        }
        List<String> configured = List.of(
                String.valueOf(properties.panEncryptionKey()),
                String.valueOf(properties.merchantKeyEncryptionKey()),
                String.valueOf(properties.totpEncryptionKey()),
                String.valueOf(properties.panHashKey()),
                String.valueOf(properties.cvvKey()),
                String.valueOf(properties.customerPiiEncryptionKey()),
                String.valueOf(properties.customerPiiHashKey()),
                String.valueOf(properties.customerTotpEncryptionKey()));
        for (String key : configured) {
            if (KNOWN_DEV_KEYS.contains(key.trim())) {
                throw new IllegalStateException(
                        "Development crypto keys must not be used outside the 'dev' and 'test' profiles");
            }
        }
    }
}