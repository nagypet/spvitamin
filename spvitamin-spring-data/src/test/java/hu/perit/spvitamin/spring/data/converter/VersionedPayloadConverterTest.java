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

package hu.perit.spvitamin.spring.data.converter;

import hu.perit.spvitamin.json.VersionedPayload;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VersionedPayloadConverterTest
{
    private final NotePayloadConverter converter = new NotePayloadConverter();


    @Test
    void shouldStoreAndReadPayloadWithVersion()
    {
        NotePayload payload = new NotePayload();
        payload.setNote("alma");

        String json = this.converter.convertToDatabaseColumn(payload);

        assertThat(json).contains("\"schema_version\":1");
        assertThat(this.converter.convertToEntityAttribute(json)).isEqualTo(payload);
    }


    @Test
    void shouldHandleMissingPayload()
    {
        assertThat(this.converter.convertToDatabaseColumn(null)).isNull();
        assertThat(this.converter.convertToEntityAttribute(null)).isNull();
        assertThat(this.converter.convertToEntityAttribute(" ")).isNull();
    }


    @Data
    @EqualsAndHashCode(callSuper = false)
    public static class NotePayload extends VersionedPayload
    {
        private String note;


        @Override
        public int getVersion()
        {
            return 1;
        }
    }


    static class NotePayloadConverter extends VersionedPayloadConverter<NotePayload>
    {
        NotePayloadConverter()
        {
            super(NotePayload.class);
        }
    }
}
