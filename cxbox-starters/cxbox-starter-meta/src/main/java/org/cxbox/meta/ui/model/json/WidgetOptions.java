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

package org.cxbox.meta.ui.model.json;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonCreator.Mode;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Getter;
import lombok.Setter;
import org.cxbox.core.util.JsonUtils;
import org.cxbox.meta.metahotreload.dto.WidgetSourceDTO;

/**
 * Widget {@code options}: a typed model over the options JSON.
 * <p>
 * The whole content of {@code options} is stored as it is, so <b>unknown properties are never lost</b> (widgets and
 * projects add their own options) and the output JSON contains everything that was in the source. Known options are
 * available through typed accessors ({@link #getHierarchy()}, {@link #getTree()}, {@link #getActionGroups()}) that
 * also provide default values. To support a new typed option add an accessor here, the storage needs no changes.
 * <p>
 * Serialization to the UI goes through {@link org.cxbox.api.util.jackson.ser.contextaware.I18NAwareObjectSerializer},
 * see {@link org.cxbox.meta.data.WidgetDTO}.
 * <p>
 * If the source is not a JSON object (absent, {@code null}, an empty array) the options are empty.
 */
public class WidgetOptions implements Serializable {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {
	};

	public static final String HIERARCHY = "hierarchy";

	public static final String TREE = "tree";

	public static final String ACTION_GROUPS = WidgetSourceDTO.ACTION_GROUPS_PROP;

	/**
	 * Content of the options: JSON object as maps, lists and simple values (serializable, order is kept).
	 */
	private final LinkedHashMap<String, Object> properties;

	public WidgetOptions() {
		this.properties = new LinkedHashMap<>();
	}

	private WidgetOptions(final LinkedHashMap<String, Object> properties) {
		this.properties = properties;
	}

	/**
	 * @param json options JSON; anything but an object (including {@code null} and an empty array) gives empty options
	 */
	@JsonCreator(mode = Mode.DELEGATING)
	public static WidgetOptions of(final JsonNode json) {
		if (json == null || !json.isObject()) {
			return new WidgetOptions();
		}
		return new WidgetOptions(MAPPER.convertValue(json, MAP_TYPE));
	}

	/**
	 * @param json options JSON string; anything but an object gives empty options
	 */
	public static WidgetOptions of(final String json) {
		return of(json == null ? null : JsonUtils.readTree(json));
	}

	/**
	 * All options as they are in the JSON, including the unknown ones.
	 */
	@JsonAnyGetter
	public Map<String, Object> getProperties() {
		return Collections.unmodifiableMap(properties);
	}

	/**
	 * Raw value of an option, {@code null} if it is not set.
	 */
	public Object get(final String name) {
		return properties.get(name);
	}

	/**
	 * Sets the raw value of an option (maps, lists and simple values), {@code null} removes the option.
	 */
	public WidgetOptions put(final String name, final Object value) {
		if (value == null) {
			properties.remove(name);
		} else {
			properties.put(name, value);
		}
		return this;
	}

	@JsonIgnore
	public boolean isEmpty() {
		return properties.isEmpty();
	}

	/**
	 * Options as a JSON tree (for code that walks the options generically).
	 */
	public JsonNode toJsonNode() {
		return MAPPER.valueToTree(properties);
	}

	/**
	 * Business components referenced by the widget ({@code options.hierarchy}); empty list if the option is not set.
	 */
	@JsonIgnore
	public List<WidgetBcHierarchy> getHierarchy() {
		final Object value = properties.get(HIERARCHY);
		if (value == null) {
			return List.of();
		}
		// WidgetBcHierarchy contains polymorphic field meta, so it is read with the application mapper
		final List<WidgetBcHierarchy> result = JsonUtils.readValue(
				HierarchyHolder.class,
				MAPPER.valueToTree(Map.of(HIERARCHY, value))
		).getHierarchy();
		return result == null ? List.of() : result;
	}

	/**
	 * Tree settings ({@code options.tree}) with default values for the options that are not set.
	 */
	@JsonIgnore
	public WidgetOptionsTree getTree() {
		final Object value = properties.get(TREE);
		return value == null ? new WidgetOptionsTree() : MAPPER.convertValue(value, WidgetOptionsTree.class);
	}

	/**
	 * Action groups ({@code options.actionGroups}), {@code null} if the option is not set.
	 */
	@JsonIgnore
	public WidgetOptionsActionGroups getActionGroups() {
		final Object value = properties.get(ACTION_GROUPS);
		return value == null ? null : MAPPER.convertValue(value, WidgetOptionsActionGroups.class);
	}

	/**
	 * Replaces {@code options.actionGroups} with the group that includes the given actions.
	 */
	public WidgetOptions setActionGroupsInclude(final List<?> include) {
		final Map<String, Object> actionGroups = new LinkedHashMap<>();
		actionGroups.put(WidgetSourceDTO.INCLUDE_PROP, new ArrayList<>(include));
		return put(ACTION_GROUPS, actionGroups);
	}

	@Override
	public boolean equals(final Object o) {
		return this == o || o instanceof WidgetOptions other && properties.equals(other.properties);
	}

	@Override
	public int hashCode() {
		return Objects.hash(properties);
	}

	@Override
	public String toString() {
		return "WidgetOptions" + properties;
	}

	@Getter
	@Setter
	@JsonIgnoreProperties(ignoreUnknown = true)
	static class HierarchyHolder {

		private List<WidgetBcHierarchy> hierarchy;

	}

}
