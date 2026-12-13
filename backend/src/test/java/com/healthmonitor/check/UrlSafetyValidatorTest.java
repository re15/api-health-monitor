package com.healthmonitor.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.healthmonitor.common.BadRequestException;
import java.net.InetAddress;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class UrlSafetyValidatorTest {

    private final UrlSafetyValidator strict = new UrlSafetyValidator(false);

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost/", "http://127.0.0.1:8080/admin", "http://169.254.169.254/latest/meta-data",
            "http://10.1.2.3/", "http://192.168.0.1/", "http://172.16.5.4/", "http://[::1]/", "http://0.0.0.0/",
            "http://100.64.0.1/", "http://[fd00::1]/"})
    void blocksPrivateAndLocalTargets(String url) {
        assertThatThrownBy(() -> strict.validate(url))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("private or local");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.com", "file:///etc/passwd", "javascript:alert(1)", "example.com", " "})
    void rejectsNonHttpUrls(String url) {
        assertThatThrownBy(() -> strict.validate(url)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsCredentialsInUrl() {
        assertThatThrownBy(() -> strict.validate("https://user:secret@8.8.8.8/"))
                .hasMessageContaining("Credentials");
    }

    @Test
    void allowsPublicIpLiteral() {
        assertThat(strict.validate("https://8.8.8.8/dns-query").getHost()).isEqualTo("8.8.8.8");
    }

    @Test
    void privateTargetsCanBeAllowedForLocalTesting() {
        assertThat(new UrlSafetyValidator(true).validate("http://localhost:9999/health").getPort()).isEqualTo(9999);
    }

    @Test
    void classifiesAddresses() throws Exception {
        assertThat(UrlSafetyValidator.isPublic(InetAddress.getByName("1.1.1.1"))).isTrue();
        assertThat(UrlSafetyValidator.isPublic(InetAddress.getByName("2606:4700:4700::1111"))).isTrue();
        assertThat(UrlSafetyValidator.isPublic(InetAddress.getByName("198.18.0.1"))).isFalse();
        assertThat(UrlSafetyValidator.isPublic(InetAddress.getByName("255.255.255.255"))).isFalse();
    }
}
