package com.petgrooming.pet_system.dto;

import java.util.List;

/** 新增毛孩的品種選單分組：name 是價目表的選單分類（例如「長毛犬種」），沒填分類時是價目表名稱。 */
public record BreedGroupView(String name, List<String> breeds) {
}
