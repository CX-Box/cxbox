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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

/**
 * {@code options.tree} of Tree widgets: names of the service fields with their default values.
 */
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class WidgetOptionsTree {

	public static final String DEFAULT_PARENT_FIELD_KEY = "parentId";

	public static final String DEFAULT_IS_LEAF_FIELD_KEY = "isLeaf";

	/**
	 * Field with the id of the parent node.
	 */
	private String parentFieldKey = DEFAULT_PARENT_FIELD_KEY;

	/**
	 * Field with the "node has no children" flag.
	 */
	private String isLeafFieldKey = DEFAULT_IS_LEAF_FIELD_KEY;

}
