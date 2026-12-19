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

package hu.perit.spvitamin.spring.security.auth;

import hu.perit.spvitamin.spring.auth.AuthorizationToken;
import hu.perit.spvitamin.spring.info.SessionUserService;
import hu.perit.spvitamin.spring.security.AuthenticatedUser;
import org.springframework.security.core.Authentication;

public interface AuthorizationService extends SessionUserService
{
    void registerAuthenticatedUserFactory(AuthenticatedUserFactory authenticatedUserFactory);

    boolean isOAuth2Authentication(Authentication authentication);

    void setAuthenticatedUser(AuthenticatedUser authenticatedUser);

    void setAuthorizationToken(AuthorizationToken token);

    AuthenticatedUser getAuthenticatedUser();
}
