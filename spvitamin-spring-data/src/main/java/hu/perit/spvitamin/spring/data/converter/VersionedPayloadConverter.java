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
import jakarta.persistence.AttributeConverter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;

/**
 * Stores a {@link VersionedPayload} as JSON. Payloads written with an older version are migrated on read. The subclass
 * needs the {@link jakarta.persistence.Converter} annotation.
 */
@RequiredArgsConstructor
public abstract class VersionedPayloadConverter<T extends VersionedPayload> implements AttributeConverter<T, String>
{
    private final Class<T> type;


    @Override
    public String convertToDatabaseColumn(T payload)
    {
        return payload != null ? payload.toJson() : null;
    }


    @Override
    public T convertToEntityAttribute(String json)
    {
        return StringUtils.isNotBlank(json) ? VersionedPayload.fromJson(json, this.type) : null;
    }
}
