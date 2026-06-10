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

package de.adorsys.keycloak.config.repository;

import de.adorsys.keycloak.config.exception.KeycloakRepositoryException;
import org.keycloak.representations.idm.RealmRepresentation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.lang.reflect.Method;
import java.util.Objects;

@Service
@ConditionalOnProperty(prefix = "run", name = "operation", havingValue = "IMPORT", matchIfMissing = true)
public class WebAuthnPolicyRepository {
    private final RealmRepository realmRepository;

    @Autowired
    public WebAuthnPolicyRepository(RealmRepository realmRepository) {
        this.realmRepository = realmRepository;
    }

    /**
     * Applies the WebAuthn policy fields (two-factor + passwordless) carried by
     * {@code importedRealm} onto the live realm.
     *
     * <p>Keycloak rebuilds each WebAuthn policy from the realm representation and,
     * on update ({@code PUT /admin/realms/{realm}}), only does so when that
     * policy's {@code *RpEntityName} gate field is present — by design since
     * Keycloak 24 (keycloak/keycloak#27700). A partial import carrying a single
     * WebAuthn field is therefore silently ignored. We work around it exactly as
     * the OTP policy is handled: fetch the existing realm (which carries the gate
     * field), overlay the WebAuthn fields the import actually sets, and PUT the
     * complete representation — so only those fields change and the rest of each
     * policy is preserved.
     *
     * <p>Reflection over the {@code WebAuthnPolicy*} getters/setters keeps this
     * forward-compatible with WebAuthn fields added in newer Keycloak versions.
     */
    public void updateWebAuthnPolicies(String realmName, RealmRepresentation importedRealm) {
        RealmRepresentation existingRealm = realmRepository.get(realmName);
        boolean changed = false;

        for (Method getter : RealmRepresentation.class.getMethods()) {
            if (!isWebAuthnGetter(getter)) {
                continue;
            }
            try {
                Object imported = getter.invoke(importedRealm);
                if (imported == null || Objects.equals(imported, getter.invoke(existingRealm))) {
                    continue;
                }
                String suffix = getter.getName().substring(getter.getName().startsWith("is") ? 2 : 3);
                Method setter = RealmRepresentation.class.getMethod("set" + suffix, getter.getReturnType());
                setter.invoke(existingRealm, imported);
                changed = true;
            } catch (ReflectiveOperationException e) {
                throw new KeycloakRepositoryException(
                        String.format("Cannot apply WebAuthn policy field '%s' to realm '%s'",
                                getter.getName(), realmName),
                        e);
            }
        }

        if (changed) {
            realmRepository.update(existingRealm);
        }
    }

    private static boolean isWebAuthnGetter(Method method) {
        String name = method.getName();
        return method.getParameterCount() == 0
                && (name.startsWith("getWebAuthnPolicy") || name.startsWith("isWebAuthnPolicy"));
    }
}
