/*
 * © OOO "SI IKS LAB", 2022-2026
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

package org.cxbox.api.util.jackson.ser.contextaware;

import static org.cxbox.api.util.i18n.LocalizationFormatter.i18n;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;

/**
 * Serializer for objects (not strings) that are localized the same way as raw JSON strings in
 * {@link I18NAwareRawStringSerializer}.
 * <p>
 * The localization ({@code LocalizationFormatter}) works with a JSON <b>string</b>: it scans the text and replaces
 * {@code {{key}}} placeholders with translations, so it knows nothing about objects. This serializer is an adapter:
 * <ol>
 *   <li>serializes the object to a JSON string with the standard serialization,</li>
 *   <li>runs the existing localization on that string,</li>
 *   <li>writes the result to the output as is (raw JSON).</li>
 * </ol>
 * The localization itself is not changed, so the output is the same as for a JSON string value.
 */
public class I18NAwareObjectSerializer extends StdSerializer<Object> {

	public static final I18NAwareObjectSerializer INSTANCE = new I18NAwareObjectSerializer();

	private static final ObjectMapper DEFAULT_MAPPER = new ObjectMapper();

	public I18NAwareObjectSerializer() {
		super(Object.class);
	}

	@Override
	public void serialize(Object value, JsonGenerator gen, SerializerProvider provider) throws IOException {
		// the mapper that runs the serialization is used, so its configuration and modules apply to the object too
		final ObjectMapper mapper = gen.getCodec() instanceof ObjectMapper codec ? codec : DEFAULT_MAPPER;
		gen.writeRawValue(i18n(mapper.writeValueAsString(value)));
	}

}
