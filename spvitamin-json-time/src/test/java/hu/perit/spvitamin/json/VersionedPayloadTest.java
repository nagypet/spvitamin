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

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VersionedPayloadTest
{
    @Test
    void toJson_shouldContainSchemaVersion()
    {
        assertThat(new PersonV3("Doe", "John").toJson())
                .isEqualTo("{\"lastName\":\"Doe\",\"firstName\":\"John\",\"schema_version\":3}");
    }


    @Test
    void fromJson_shouldReadCurrentVersion()
    {
        PersonV3 person = new PersonV3("Doe", "John");

        assertThat(VersionedPayload.fromJson(person.toJson(), PersonV3.class)).isEqualTo(person);
    }


    @Test
    void fromJson_shouldMigrateThroughAllIntermediateVersions()
    {
        assertThat(VersionedPayload.fromJson("{\"schema_version\":1,\"name\":\"Doe John\"}", PersonV3.class))
                .isEqualTo(new PersonV3("Doe", "John"));
    }


    @Test
    void fromJson_shouldMigrateLegacyPayload()
    {
        assertThat(VersionedPayload.fromJson("{\"nameParts\":[\"Doe\",\"John\"]}", PersonV3.class))
                .isEqualTo(new PersonV3("Doe", "John"));
    }


    @Test
    void fromJson_shouldFail_whenThereIsNoLegacyClass()
    {
        assertThatThrownBy(() -> VersionedPayload.fromJson("{\"name\":\"Doe John\"}", PersonV1.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("schema_version")
                .hasMessageContaining("PersonV1");
    }


    @Test
    void fromJson_shouldFail_whenStoredVersionIsNewer()
    {
        assertThatThrownBy(() -> VersionedPayload.fromJson("{\"schema_version\":2}", PersonV1.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot downgrade");
    }


    @Test
    void fromJson_shouldFail_whenMigrationPathIsMissing()
    {
        assertThatThrownBy(() -> VersionedPayload.fromJson("{\"schema_version\":0}", PersonV1.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing migration path");
    }


    @Data
    static class LegacyPerson
    {
        private String[] nameParts;
    }


    @Data
    @EqualsAndHashCode(callSuper = false)
    static class PersonV1 extends VersionedPayload
    {
        private String name;


        @Override
        public int getVersion()
        {
            return 1;
        }
    }


    @Data
    @EqualsAndHashCode(callSuper = false)
    static class PersonV2 extends VersionedPayload
    {
        private String fullName;


        @Override
        public int getVersion()
        {
            return 2;
        }


        @Override
        protected Class<? extends VersionedPayload> getPreviousVersionClass()
        {
            return PersonV1.class;
        }


        @Override
        protected VersionedPayload migrateFrom(VersionedPayload previous)
        {
            PersonV2 person = new PersonV2();
            person.setFullName(((PersonV1) previous).getName());
            return person;
        }
    }


    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = false)
    static class PersonV3 extends VersionedPayload
    {
        private String lastName;
        private String firstName;


        @Override
        public int getVersion()
        {
            return 3;
        }


        @Override
        protected Class<? extends VersionedPayload> getPreviousVersionClass()
        {
            return PersonV2.class;
        }


        @Override
        protected VersionedPayload migrateFrom(VersionedPayload previous)
        {
            String[] nameParts = ((PersonV2) previous).getFullName().split(" ");
            return new PersonV3(nameParts[0], nameParts[1]);
        }


        @Override
        protected Class<?> getLegacyClass()
        {
            return LegacyPerson.class;
        }


        @Override
        protected VersionedPayload migrateFromLegacy(Object legacy)
        {
            String[] nameParts = ((LegacyPerson) legacy).getNameParts();
            return new PersonV3(nameParts[0], nameParts[1]);
        }
    }
}
