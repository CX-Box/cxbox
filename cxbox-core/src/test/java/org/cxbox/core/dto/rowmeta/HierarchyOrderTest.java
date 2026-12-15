/*
 * © OOO "SI IKS LAB", 2022-2023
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

package org.cxbox.core.dto.rowmeta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.cxbox.api.data.dto.hierarhy.grouping.Hierarchy;
import org.cxbox.api.data.dto.hierarhy.grouping.SubTree;
import org.junit.jupiter.api.Test;

/**
 * CXBOX-653. The order of {@code .add(...)} of defaultGroupingHierarchy is kept: the frontend shows the groups in it.
 * The values are not in the order of their hash codes, so a HashSet would change the order.
 */
class HierarchyOrderTest {

	private static List<String> values(Set<? extends SubTree<?, ?>> subTrees) {
		return subTrees.stream().map(subTree -> String.valueOf(subTree.getValue())).collect(Collectors.toList());
	}

	@Test
	void levelKeepsOrderOfAdd() {
		var hierarchy = new Hierarchy<String, Hierarchy<String, ?>>()
				.add("Middle")
				.add("High")
				.add("Low")
				.add("Top")
				.add("Bottom");

		assertEquals(List.of("Middle", "High", "Low", "Top", "Bottom"), values(hierarchy.getSubTrees()));
	}

	@Test
	@SuppressWarnings({"unchecked", "rawtypes"})
	void childKeepsOrderOfAdd() {
		var hierarchy = new Hierarchy<String, Hierarchy<String, ?>>()
				.add("Middle")
				.add("High", child -> child.add("Middle").add("High").add("Low"));

		var high = hierarchy.getSubTrees().stream().filter(subTree -> "High".equals(subTree.getValue())).findFirst().orElseThrow();

		assertEquals(List.of("Middle", "High"), values(hierarchy.getSubTrees()));
		assertEquals(List.of("Middle", "High", "Low"), values((Set) high.getChild()));
	}

	@Test
	void toHierarchyKeepsOrderOfSource() {
		var source = new java.util.LinkedHashMap<String, Set<String>>();
		source.put("Middle", Set.of());
		source.put("High", Set.of());
		source.put("Low", Set.of());

		var hierarchy = source.entrySet().stream().collect(Hierarchy.<Map.Entry<String, Set<String>>, String, Hierarchy<String, ?>>toHierarchy(
				Map.Entry::getKey
		));

		assertEquals(List.of("Middle", "High", "Low"), values(hierarchy.getSubTrees()));
	}

}
