/*-
 * ---license-start
 * keycloak-config-cli
 * ---
 * Copyright (C) 2017 - 2021 adorsys GmbH & Co. KG @ https://adorsys.com
 * ---
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ---license-end
 */

package de.adorsys.keycloak.config.properties;

import de.adorsys.keycloak.config.extensions.GithubActionsExtension;
import de.adorsys.keycloak.config.properties.ImportConfigProperties.ImportManagedProperties;
import de.adorsys.keycloak.config.properties.ImportConfigProperties.ImportManagedProperties.ImportManagedPropertiesValues;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

/**
 * The global {@code import.managed.no-delete} switch forces EVERY per-resource
 * managed strategy to NO_DELETE — overriding even kinds explicitly configured
 * FULL — so keycloak-config-cli never orphan-prunes any managed entity. A
 * single adopt-only knob on top of the per-kind {@code import.managed.<entity>}
 * toggles.
 */
@ExtendWith(SpringExtension.class)
@ExtendWith(GithubActionsExtension.class)
@SpringBootTest(classes = {ImportManagedNoDeleteGlobalTest.TestConfiguration.class})
@TestPropertySource(properties = {
        "spring.main.log-startup-info=false",
        "import.files.locations=none",
        "import.managed.no-delete=true",
        // explicitly FULL — must still collapse to NO_DELETE under the global switch
        "import.managed.client=full",
        "import.managed.role=full"
})
class ImportManagedNoDeleteGlobalTest {

    @Autowired
    private ImportConfigProperties properties;

    @Test
    @SuppressWarnings("java:S2699")
    void globalNoDeleteForcesEveryManagedStrategyToNoDelete() {
        ImportManagedProperties m = properties.getManaged();
        assertThat(m.isNoDelete(), is(true));

        ImportManagedPropertiesValues[] all = {
                m.getRequiredAction(), m.getGroup(), m.getSubGroup(), m.getClientScope(),
                m.getScopeMapping(), m.getClientScopeMapping(), m.getComponent(), m.getSubComponent(),
                m.getAuthenticationFlow(), m.getIdentityProvider(), m.getIdentityProviderMapper(),
                m.getRole(), m.getClient(), m.getClientAuthorizationResources(),
                m.getClientAuthorizationPolicies(), m.getClientAuthorizationScopes(),
                m.getMessageBundles(), m.getOrganization(), m.getWorkflow()
        };
        for (ImportManagedPropertiesValues value : all) {
            assertThat(value, is(ImportManagedPropertiesValues.NO_DELETE));
        }
    }

    @EnableConfigurationProperties(ImportConfigProperties.class)
    public static class TestConfiguration {
        // nothing
    }
}
