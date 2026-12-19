/*
 * Copyright 2020-2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package hu.perit.spvitamin.spring.config;

import hu.perit.spvitamin.spring.exception.ResourceNotFoundException;
import hu.perit.spvitamin.spring.resource.Resources;
import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Peter Nagy
 */


@Data
@Component
@ConfigurationProperties("security")
@Slf4j
public class SecurityProperties
{
    public enum Mode
    {
        RESOURCE_SERVER,
        AUTHORIZATION_SERVER,
        NONE
    }


    private String[] allowedOrigins;
    private String[] allowedHeaders;
    private String[] allowedMethods;
    private String swaggerAccess = "*";
    private String managementEndpointsAccess = "*";
    private String adminGuiAccess = "*";
    private String adminEndpointsAccess = "*";
    private boolean productionMode = true;
    private Mode mode = Mode.AUTHORIZATION_SERVER;


    @NestedConfigurationProperty
    private AuthConfiguration auth;

    @NestedConfigurationProperty
    private OAuth2Configuration oauth2;

    /**
     * Example configuration
     * security.additional-security-headers.FP=Feature-Policy=accelerometer 'none'; ambient-light-sensor 'none'; autoplay 'none'; battery 'none'; camera 'none'; display-capture 'none'; document-domain 'none'; encrypted-media 'none'; geolocation 'none'; gyroscope 'none'; magnetometer 'none'; microphone 'none'; midi 'none'; payment 'none'; usb 'none'
     */
    private Map<String, String> additionalSecurityHeaders = new HashMap<>();


    @PostConstruct
    void init()
    {
        log.debug(this.toString());
        if (this.mode == SecurityProperties.Mode.AUTHORIZATION_SERVER)
        {
            if (this.auth == null && (this.oauth2 == null || this.oauth2.getProviders().isEmpty()))
            {
                throw new IllegalStateException("auth or oauth2 must be set!");
            }
            // In case of oauth2 either clientSecret or clientSecretFile must be set
            if (this.oauth2 != null)
            {
                for (Map.Entry<String, SecurityProperties.OAuth2Provider> stringOAuth2ProviderEntry : this.oauth2.getProviders().entrySet())
                {
                    SecurityProperties.OAuth2Provider provider = stringOAuth2ProviderEntry.getValue();
                    if (StringUtils.isBlank(provider.getClientSecret()) && StringUtils.isBlank(provider.getClientSecretFile()))
                    {
                        throw new IllegalStateException("Either clientSecret or clientSecretFile must be set!");
                    }
                }
            }
        }
        else if (this.mode == SecurityProperties.Mode.RESOURCE_SERVER)
        {
            if (this.auth == null)
            {
                throw new IllegalStateException("auth must be set! Please ensure to set the very same clientId and cookie-names as at the auth-service!");
            }
        }
    }


    @Data
    public static class OAuth2Configuration
    {
        private Map<String, OAuth2Provider> providers = new HashMap<>();
        private Map<String, WellKnownEndpoints> wellKnownEndpoints = new HashMap<>();
    }


    @Data
    public static class OAuth2Provider
    {
        @NotNull
        private String displayName;
        private String issuerUri;
        private String redirectUri = "{baseUrl}/login/oauth2/code/{registrationId}";
        @NotNull
        private String clientId;
        private String clientSecret;
        private String clientSecretFile;
        private List<String> scopes = List.of("openid", "profile", "email");
        private List<String> grantTypes = List.of("authorization_code");


        public synchronized String getClientSecret()
        {
            if (StringUtils.isNotBlank(this.clientSecret))
            {
                return this.clientSecret;
            }
            else if (StringUtils.isNotBlank(this.clientSecretFile))
            {
                // Load the client secret from the file
                try (InputStream is = Resources.getResourceAsInputStream(this.clientSecretFile))
                {
                    this.clientSecret = StreamUtils.copyToString(is, StandardCharsets.UTF_8).trim();
                    return this.clientSecret;
                }
                catch (ResourceNotFoundException | IOException e)
                {
                    throw new RuntimeException("Failed to load client secret", e);
                }
            }
            throw new IllegalStateException("Neither clientSecret nor clientSecretFile is set!");
        }
    }


    @Data
    public static class WellKnownEndpoints
    {
        private String authorizationUri;
        private String tokenUri;
        private String jwkSetUri;
        private String userInfoUri;
        private String userNameAttributeName;
    }


    @Data
    public static class AuthConfiguration
    {
        @NotNull
        private String clientId;
        // If this is set to false, the AuthorizationToken class will not contain a jwt field if the request comes from a browser,
        // but instead the token will be put into a cookie
        private boolean allowTokenInResponse = false;
        private String accessTokenCookieName = "spvitamin-auth-at";
        private String refreshTokenCookieName = "spvitamin-auth-rt";
    }
}
