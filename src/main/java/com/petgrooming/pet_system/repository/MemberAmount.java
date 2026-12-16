package com.petgrooming.pet_system.repository;

/** 依會員加總金額的查詢結果。 */
public interface MemberAmount {

    Long getUserId();

    String getUsername();

    String getName();

    Long getAmount();
}
