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

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.SneakyThrows;
import org.cxbox.meta.ui.model.BcField;
import org.cxbox.meta.ui.model.BcField.Attribute;
import org.junit.jupiter.api.Test;

class WidgetOptionsFieldExtractorTest {

	@Test
	void collectsFieldKeysAtAnyDepthAndInArrays() {
		var fields = extract("List",
				"{'stats': {'valueFieldKey': 'total', 'titleFieldKey': 'name'},"
						+ " 'chart': {'groups': [{'details': {'xValueFieldKey': 'x'}}]},"
						+ " 'relationGraphConfig': {'nodeFieldKeys': ['a', 'b']},"
						+ " 'layout': {'rows': [{'cols': [{'fieldKey': 'c'}]}]}}"
		);

		assertThat(names(fields)).containsExactlyInAnyOrder("total", "name", "x", "a", "b", "c");
	}

	@Test
	void collectsNamedExceptions() {
		var fields = extract("Steps", "{'stepsDictionaryKey': 'steps', 'documentFileIdKey': 'docId'}");

		assertThat(names(fields)).containsExactlyInAnyOrder("steps", "docId");
	}

	@Test
	void ignoresNonFieldPropertiesAndNonTextValues() {
		var fields = extract("List",
				"{'title': 'someTitle', 'actionKey': 'action', 'emptyFieldKey': '', 'nullFieldKey': null,"
						+ " 'numberFieldKey': 1, 'objectFieldKey': {'valueFieldKey': 'nested'}}"
		);

		assertThat(names(fields)).containsExactly("nested");
	}

	@Test
	void skipsTopLevelHierarchyBlockOnly() {
		var fields = extract("List",
				"{'hierarchy': [{'bcName': 'other', 'assocValueKey': 'x', 'fields': [{'key': 'y', 'valueFieldKey': 'z'}]}],"
						+ " 'stats': {'hierarchy': {'valueFieldKey': 'nestedHierarchy'}}}"
		);

		assertThat(names(fields)).containsExactly("nestedHierarchy");
	}

	@Test
	void treeDefaultParentIdIsAddedWhenNotOverridden() {
		assertThat(names(extract("Tree", null))).containsExactly("parentId");
		assertThat(names(extract("Tree", "{}"))).containsExactly("parentId");
		assertThat(names(extract("PickTreePopup", "{'tree': {'isLeafFieldKey': 'leaf'}}")))
				.containsExactlyInAnyOrder("parentId", "leaf");
	}

	@Test
	void treeDefaultIsReplacedByOverride() {
		var fields = extract("Tree", "{'tree': {'parentFieldKey': 'parent'}}");

		assertThat(names(fields)).containsExactly("parent");
	}

	@Test
	void otherWidgetTypesHaveNoDefaults() {
		assertThat(extract("List", null)).isEmpty();
		assertThat(extract("Info", "{}")).isEmpty();
	}

	@Test
	void fieldsBelongToWidgetBcAndAreMarkedWithWidgetName() {
		var fields = extract("Tree", "{'tree': {'parentFieldKey': 'parent'}}");

		assertThat(fields).singleElement().satisfies(field -> {
			assertThat(field.getBc()).isEqualTo("bc");
			assertThat(field.<String>getAttribute(Attribute.WIDGET_NAME)).isEqualTo("widget");
		});
	}

	@Test
	void noFieldsWithoutBc() {
		assertThat(WidgetOptionsFieldExtractor.extract("widget", null, "Tree", null)).isEmpty();
	}

	private static Set<String> names(Set<BcField> fields) {
		return fields.stream().map(BcField::getName).collect(Collectors.toSet());
	}

	@SneakyThrows
	private static Set<BcField> extract(String widgetType, String singleQuotedJson) {
		JsonNode node = singleQuotedJson == null ? null : new ObjectMapper().readTree(singleQuotedJson.replace('\'', '"'));
		return WidgetOptionsFieldExtractor.extract("widget", "bc", widgetType, node);
	}

}
