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

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import lombok.SneakyThrows;
import org.apache.commons.lang3.SerializationUtils;
import org.cxbox.core.config.JacksonConfig;
import org.cxbox.core.util.SpringBeanUtils;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@DirtiesContext
@SpringJUnitConfig({JacksonConfig.class, SpringBeanUtils.class})
class WidgetOptionsTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void unknownPropertiesAreKeptAsIs() {
		var json = "{'custom': {'a': [1, 2, {'b': null}]}, 'flag': true, 'title': 'text',"
				+ " 'hierarchy': [{'bcName': 'bc', 'fields': []}]}";

		assertThat(roundTrip(json)).isEqualTo(tree(json));
	}

	@Test
	void notAnObjectGivesEmptyOptions() {
		assertThat(read("[]").isEmpty()).isTrue();
		assertThat(read("null").isEmpty()).isTrue();
		assertThat(WidgetOptions.of((JsonNode) null).isEmpty()).isTrue();
		assertThat(write(new WidgetOptions())).isEqualTo("{}");
	}

	@Test
	void treeHasDefaultsWhenNotSet() {
		assertThat(read("{}").getTree().getParentFieldKey()).isEqualTo("parentId");
		assertThat(read("{}").getTree().getIsLeafFieldKey()).isEqualTo("isLeaf");

		var tree = read("{'tree': {'parentFieldKey': 'parent', 'unknown': 1}}").getTree();
		assertThat(tree.getParentFieldKey()).isEqualTo("parent");
		assertThat(tree.getIsLeafFieldKey()).isEqualTo("isLeaf");
	}

	@Test
	void defaultsAreNotAddedToOutput() {
		assertThat(roundTrip("{}")).isEqualTo(tree("{}"));
		assertThat(roundTrip("{'tree': {}}")).isEqualTo(tree("{'tree': {}}"));
	}

	@Test
	void hierarchyIsTyped() {
		var hierarchy = read("{'hierarchy': [{'bcName': 'bc', 'assocValueKey': 'assoc',"
				+ " 'fields': [{'key': 'name', 'title': 'Name', 'type': 'input'}]}]}").getHierarchy();

		assertThat(hierarchy).singleElement().satisfies(item -> {
			assertThat(item.getBcName()).isEqualTo("bc");
			assertThat(item.getAssocValueKey()).isEqualTo("assoc");
			assertThat(item.getFields()).singleElement().satisfies(field -> assertThat(field.getKey()).isEqualTo("name"));
		});
		assertThat(read("{}").getHierarchy()).isEmpty();
	}

	@Test
	void actionGroupsIncludeReplacesTheOption() {
		var options = read("{'actionGroups': {'include': ['old'], 'other': 1}, 'custom': 'x'}")
				.setActionGroupsInclude(List.of("a", "b"));

		assertThat(options.getActionGroups().getInclude()).containsExactly("a", "b");
		assertThat(options.toJsonNode())
				.isEqualTo(tree("{'actionGroups': {'include': ['a', 'b']}, 'custom': 'x'}"));
		assertThat(new WidgetOptions().getActionGroups()).isNull();
	}

	@Test
	void isSerializableAndCloneKeepsContent() {
		var options = read("{'custom': {'a': [1, 2]}, 'hierarchy': [{'bcName': 'bc', 'fields': []}]}");

		var copy = SerializationUtils.clone(options);

		assertThat(copy).isEqualTo(options).isNotSameAs(options);
		copy.put("custom", "changed");
		assertThat(options.get("custom")).isNotEqualTo("changed");
	}

	private static WidgetOptions read(String singleQuotedJson) {
		return WidgetOptions.of(tree(singleQuotedJson));
	}

	@SneakyThrows
	private static JsonNode tree(String singleQuotedJson) {
		return MAPPER.readTree(singleQuotedJson.replace('\'', '"'));
	}

	@SneakyThrows
	private static String write(WidgetOptions options) {
		return MAPPER.writeValueAsString(options);
	}

	@SneakyThrows
	private static JsonNode roundTrip(String singleQuotedJson) {
		return MAPPER.readTree(write(MAPPER.readValue(singleQuotedJson.replace('\'', '"'), WidgetOptions.class)));
	}

}
