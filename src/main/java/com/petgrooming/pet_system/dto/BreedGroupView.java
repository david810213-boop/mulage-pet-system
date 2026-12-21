package com.petgrooming.pet_system.dto;

import java.util.List;

/** 新增毛孩的品種選單分組：一張價目表一組，name 是價目表名稱（例如「短毛貓」），breeds 是表上的品種。 */
public record BreedGroupView(String name, List<String> breeds) {
}
