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

package hu.perit.spvitamin.json;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.SneakyThrows;
import tools.jackson.databind.JsonNode;

/**
 * Base class for JSON payloads that carry their own schema version, e.g. the JSON column of a database table.
 *
 * <p>The version is stored in the JSON under the key {@code "schema_version"}, so reading a payload does not require
 * the caller to know the version. Payloads written with an older version are migrated on read:</p>
 * <ul>
 *   <li>If the stored version is older than the current one, the JSON is read as {@link #getPreviousVersionClass()}
 *       (recursively through all intermediate versions) and converted by {@link #migrateFrom(VersionedPayload)}.</li>
 *   <li>If the JSON has no {@code "schema_version"}, it was written before the class became versioned. It is read as
 *       {@link #getLegacyClass()} and converted by {@link #migrateFromLegacy(Object)}.</li>
 * </ul>
 *
 * <p>The first version of a payload only has to implement {@link #getVersion()}. Subclasses must be accessible
 * and must have a public no-arg constructor.</p>
 *
 * @author Peter Nagy
 */
public abstract class VersionedPayload
{
    public static final String VERSION = "schema_version";


    public String toJson()
    {
        return JSonSerializer.toJson(this);
    }


    /**
     * Returns the schema version of this class. Implementations must return a compile-time constant
     * (e.g. {@code return 1;}). Versions start from 1.
     */
    @JsonProperty(value = VERSION, access = JsonProperty.Access.READ_ONLY)
    public abstract int getVersion();


    /**
     * Reads a payload from JSON and migrates it to the version of the {@code targetClass} if necessary.
     */
    @SuppressWarnings("unchecked")
    @SneakyThrows
    public static <T extends VersionedPayload> T fromJson(String json, Class<T> targetClass)
    {
        JsonNode node = SpvitaminObjectMapper.getJsonMapper().readTree(json);
        T instance = targetClass.getDeclaredConstructor().newInstance();

        if (!node.has(VERSION))
        {
            return (T) instance.migrateFromLegacy(readLegacy(json, instance));
        }

        int jsonVersion = node.get(VERSION).asInt();
        int currentVersion = instance.getVersion();

        if (jsonVersion == currentVersion)
        {
            return JSonSerializer.fromJson(json, targetClass);
        }

        if (jsonVersion > currentVersion)
        {
            throw new IllegalArgumentException(String.format(
                    "Cannot downgrade %s from version %d to %d",
                    targetClass.getSimpleName(), jsonVersion, currentVersion));
        }

        // Stored version is older than current: migrate upward recursively
        Class<? extends VersionedPayload> previousClass = instance.getPreviousVersionClass();
        if (previousClass == null)
        {
            throw new IllegalStateException(String.format(
                    "Missing migration path in %s for stored version %d (current: %d)",
                    targetClass.getSimpleName(), jsonVersion, currentVersion));
        }

        return (T) instance.migrateFrom(fromJson(json, previousClass));
    }


    private static Object readLegacy(String json, VersionedPayload instance)
    {
        Class<?> legacyClass = instance.getLegacyClass();
        if (legacyClass == null)
        {
            throw new IllegalStateException(String.format(
                    "JSON has no '%s' field and %s does not define a legacy class for migration",
                    VERSION, instance.getClass().getSimpleName()));
        }
        return JSonSerializer.fromJson(json, legacyClass);
    }


    /**
     * Returns the class of the immediately preceding schema version, {@code null} if there is none. Override together
     * with {@link #migrateFrom(VersionedPayload)}.
     */
    protected Class<? extends VersionedPayload> getPreviousVersionClass()
    {
        return null;
    }


    /**
     * Converts the previous version to this version. The argument is an instance of the class returned by
     * {@link #getPreviousVersionClass()}.
     */
    protected VersionedPayload migrateFrom(VersionedPayload previous)
    {
        throw new UnsupportedOperationException("Migration from a previous version is not supported in " + getClass().getSimpleName());
    }


    /**
     * Returns the class of the payloads that were written without {@code "schema_version"}, {@code null} if there are
     * no such payloads. It can be any class. Override together with {@link #migrateFromLegacy(Object)}.
     */
    protected Class<?> getLegacyClass()
    {
        return null;
    }


    /**
     * Converts a payload written without {@code "schema_version"} to this version. The argument is an instance of the
     * class returned by {@link #getLegacyClass()}.
     */
    protected VersionedPayload migrateFromLegacy(Object legacy)
    {
        throw new UnsupportedOperationException("Legacy migration is not supported in " + getClass().getSimpleName());
    }
}
