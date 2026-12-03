/*
 * Copyright © 2015 The Gravitee team (http://gravitee.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gravitee.rest.api.management.v2.rest.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.gravitee.repository.management.model.ApplicationType;
import io.gravitee.rest.api.model.application.AgentSettings;
import io.gravitee.rest.api.model.application.ApplicationListItem;
import io.gravitee.rest.api.model.application.ApplicationSettings;
import io.gravitee.rest.api.model.application.OAuthClientSettings;
import io.gravitee.rest.api.model.application.SimpleApplicationSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class ApplicationMapperTest {

    private static final String SECRET = "super-secret";

    private final ApplicationMapper mapper = ApplicationMapper.INSTANCE;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void should_use_the_simple_application_client_id() {
        ApplicationListItem application = application(
            ApplicationType.SIMPLE,
            ApplicationSettings.builder()
                .app(SimpleApplicationSettings.builder().clientId("simple-client").build())
                .oauth(OAuthClientSettings.builder().clientId("oauth-client").clientSecret(SECRET).build())
                .build()
        );

        assertEquals("simple-client", mapper.mapToBaseApplication(application).getClientId());
    }

    @Test
    void should_use_the_oauth_client_id_for_other_application_types() throws Exception {
        ApplicationListItem application = application(
            ApplicationType.WEB,
            ApplicationSettings.builder()
                .app(SimpleApplicationSettings.builder().clientId("simple-client").build())
                .oauth(OAuthClientSettings.builder().clientId("oauth-client").clientSecret(SECRET).build())
                .build()
        );

        var mapped = mapper.mapToBaseApplication(application);

        assertEquals("oauth-client", mapped.getClientId());
        String body = json.writeValueAsString(mapped);
        assertFalse(body.contains(SECRET));
        assertFalse(body.contains("clientSecret"));
        assertFalse(body.contains("client_secret"));
    }

    @Test
    void should_use_the_agent_client_id() {
        ApplicationListItem application = application(
            ApplicationType.AGENT,
            ApplicationSettings.builder()
                .agent(AgentSettings.builder().clientId("agent-client").build())
                .app(SimpleApplicationSettings.builder().clientId("simple-client").build())
                .oauth(OAuthClientSettings.builder().clientId("oauth-client").clientSecret(SECRET).build())
                .build()
        );

        assertEquals("agent-client", mapper.mapToBaseApplication(application).getClientId());
    }

    @Test
    void should_return_null_when_the_client_id_is_missing_or_blank() {
        assertNull(mapper.mapToBaseApplication(null));
        assertNull(mapper.mapToBaseApplication(application(ApplicationType.SIMPLE, null)).getClientId());
        assertNull(
            mapper
                .mapToBaseApplication(
                    application(
                        ApplicationType.SIMPLE,
                        ApplicationSettings.builder().app(SimpleApplicationSettings.builder().clientId("   ").build()).build()
                    )
                )
                .getClientId()
        );
        assertNull(
            mapper
                .mapToBaseApplication(
                    application(
                        ApplicationType.WEB,
                        ApplicationSettings.builder().app(SimpleApplicationSettings.builder().clientId("simple-client").build()).build()
                    )
                )
                .getClientId()
        );
    }

    @Test
    void should_map_the_client_id_of_each_application_in_a_list() {
        var mapped = mapper.mapToBaseApplicationList(
            List.of(
                application(
                    ApplicationType.SIMPLE,
                    ApplicationSettings.builder().app(SimpleApplicationSettings.builder().clientId("simple-client").build()).build()
                )
            )
        );

        assertEquals("simple-client", mapped.get(0).getClientId());
    }

    private static ApplicationListItem application(ApplicationType type, ApplicationSettings settings) {
        return ApplicationListItem.builder().id("app-1").type(type.name()).settings(settings).build();
    }
}
