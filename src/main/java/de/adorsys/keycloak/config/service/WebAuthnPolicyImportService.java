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

package de.adorsys.keycloak.config.service;

import de.adorsys.keycloak.config.repository.WebAuthnPolicyRepository;
import org.keycloak.representations.idm.RealmRepresentation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.lang.reflect.Method;

/**
 * Updates the realm's WebAuthn policies (two-factor + passwordless) on import,
 * working around Keycloak's gate that silently drops WebAuthn fields from a
 * partial realm update unless the policy's {@code *RpEntityName} is present
 * (keycloak/keycloak#27700). Mirrors {@link OtpPolicyImportService}; the actual
 * fetch-overlay-update lives in {@link WebAuthnPolicyRepository}.
 */
@Service
@ConditionalOnProperty(prefix = "run", name = "operation", havingValue = "IMPORT", matchIfMissing = true)
public class WebAuthnPolicyImportService {
    private final WebAuthnPolicyRepository webAuthnPolicyRepository;

    @Autowired
    public WebAuthnPolicyImportService(WebAuthnPolicyRepository webAuthnPolicyRepository) {
        this.webAuthnPolicyRepository = webAuthnPolicyRepository;
    }

    public void updateWebAuthnPolicies(String realmName, RealmRepresentation realmRepresentation) {
        if (definesWebAuthnPolicyField(realmRepresentation)) {
            webAuthnPolicyRepository.updateWebAuthnPolicies(realmName, realmRepresentation);
        }
    }

    /** Whether the import sets any WebAuthn policy field at all (else: nothing to do). */
    private static boolean definesWebAuthnPolicyField(RealmRepresentation rep) {
        for (Method getter : RealmRepresentation.class.getMethods()) {
            String name = getter.getName();
            if (getter.getParameterCount() != 0
                    || !(name.startsWith("getWebAuthnPolicy") || name.startsWith("isWebAuthnPolicy"))) {
                continue;
            }
            try {
                if (getter.invoke(rep) != null) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
                // Unreadable getter — treat as absent and keep scanning.
            }
        }
        return false;
    }
}
