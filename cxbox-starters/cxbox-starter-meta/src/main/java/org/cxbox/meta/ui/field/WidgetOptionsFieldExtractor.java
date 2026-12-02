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

package org.cxbox.meta.ui.field;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.cxbox.core.util.JsonUtils;
import org.cxbox.meta.data.WidgetDTO;
import org.cxbox.meta.ui.model.BcField;
import org.cxbox.meta.ui.model.BcField.Attribute;

/**
 * Collects the "service" fields of a widget that are referenced from {@code widget.options}.
 * <p>
 * Widget parameters can be overridden in {@code options} (for example {@code options.tree.parentFieldKey}), and the
 * referenced fields have to be returned to the UI even if they are not listed in the {@code fields} block.
 * <p>
 * <b>What is collected</b>. {@code options} is walked recursively (objects and arrays, any depth). The text value of
 * every property whose name is {@code fieldKey}/{@code fieldKeys} or ends with {@code FieldKey}/{@code FieldKeys}
 * is treated as a field of the widget business component (for {@code ...FieldKeys} the value is an array of names).
 * New options that follow this naming convention need no changes here.
 * <p>
 * <b>Exceptions</b>. Properties that reference fields but do not follow the naming convention are listed explicitly in
 * {@link #EXTRA_FIELD_KEYS}.
 * <p>
 * <b>Skipped blocks</b>. The top-level {@code hierarchy} block references fields of other business components and is
 * handled by {@link HierarchyFieldExtractor}.
 * <p>
 * <b>Defaults</b>. If a widget type has a service field that is used when the option is not set, it is listed in
 * {@link #DEFAULT_FIELDS}; the default is added only when the option is absent in {@code options}. Only static defaults
 * are supported: a default that depends on other metadata (for example "the first field of the fields block") must not
 * be added here.
 * <p>
 * Whether the fields exist in the DTO is not checked here, as for the fields of the {@code fields} block.
 */
public final class WidgetOptionsFieldExtractor {

	private static final String FIELD_KEY = "fieldKey";

	private static final String FIELD_KEYS = "fieldKeys";

	private static final String FIELD_KEY_SUFFIX = "FieldKey";

	private static final String FIELD_KEYS_SUFFIX = "FieldKeys";

	/**
	 * Top-level options blocks that belong to other business components.
	 */
	private static final Set<String> SKIPPED_TOP_LEVEL_BLOCKS = Set.of("hierarchy");

	/**
	 * Options that reference a field of the widget business component, but are not named {@code ...FieldKey(s)}.
	 */
	private static final Set<String> EXTRA_FIELD_KEYS = Set.of(
			"stepsDictionaryKey",
			"documentFileIdKey",
			"documentFileNameKey",
			"signatureFileIdKey",
			"signatureFileNameKey",
			"signatureFileBaseNameKey",
			"encryptedFileIdKey",
			"encryptedFileNameKey",
			"encryptedFileBaseNameKey"
	);

	/**
	 * Fields that are used by widget type when the option is not set: widget type -> default fields.
	 */
	private static final Map<String, List<DefaultField>> DEFAULT_FIELDS = Map.of(
			"Tree", List.of(new DefaultField(List.of("tree", "parentFieldKey"), "parentId")),
			"PickTreePopup", List.of(new DefaultField(List.of("tree", "parentFieldKey"), "parentId"))
	);

	private WidgetOptionsFieldExtractor() {
	}

	public static Set<BcField> extract(final WidgetDTO widget) {
		final JsonNode options = StringUtils.isBlank(widget.getOptions()) ? null : JsonUtils.readTree(widget.getOptions());
		return extract(widget.getName(), widget.getBcName(), widget.getType(), options);
	}

	public static Set<BcField> extract(final String widgetName, final String bc, final String widgetType,
			final JsonNode options) {
		final Set<BcField> fields = new HashSet<>();
		if (StringUtils.isBlank(bc)) {
			return fields;
		}
		if (options != null && options.isObject()) {
			walk(widgetName, bc, options, true, fields);
		}
		for (final DefaultField defaultField : DEFAULT_FIELDS.getOrDefault(widgetType, List.of())) {
			if (!defaultField.isSet(options)) {
				fields.add(newField(widgetName, bc, defaultField.fieldName()));
			}
		}
		return fields;
	}

	private static void walk(final String widgetName, final String bc, final JsonNode node, final boolean topLevel,
			final Set<BcField> fields) {
		if (node.isObject()) {
			for (final Iterator<Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
				final Entry<String, JsonNode> property = it.next();
				if (topLevel && SKIPPED_TOP_LEVEL_BLOCKS.contains(property.getKey())) {
					continue;
				}
				if (isFieldReference(property.getKey())) {
					addFieldNames(widgetName, bc, property.getValue(), fields);
				}
				walk(widgetName, bc, property.getValue(), false, fields);
			}
		} else if (node.isArray()) {
			node.forEach(item -> walk(widgetName, bc, item, false, fields));
		}
	}

	private static void addFieldNames(final String widgetName, final String bc, final JsonNode value,
			final Set<BcField> fields) {
		if (value.isTextual()) {
			if (StringUtils.isNotBlank(value.asText())) {
				fields.add(newField(widgetName, bc, value.asText()));
			}
		} else if (value.isArray()) {
			value.forEach(item -> addFieldNames(widgetName, bc, item, fields));
		}
	}

	private static boolean isFieldReference(final String propertyName) {
		return propertyName.equals(FIELD_KEY)
				|| propertyName.equals(FIELD_KEYS)
				|| propertyName.endsWith(FIELD_KEY_SUFFIX)
				|| propertyName.endsWith(FIELD_KEYS_SUFFIX)
				|| EXTRA_FIELD_KEYS.contains(propertyName);
	}

	private static BcField newField(final String widgetName, final String bc, final String fieldName) {
		return new BcField(bc, fieldName).putAttribute(Attribute.WIDGET_NAME, widgetName);
	}

	private record DefaultField(List<String> optionPath, String fieldName) {

		boolean isSet(final JsonNode options) {
			JsonNode node = options;
			for (final String name : optionPath) {
				if (node == null) {
					return false;
				}
				node = node.get(name);
			}
			return node != null && node.isTextual() && StringUtils.isNotBlank(node.asText());
		}

	}

}
