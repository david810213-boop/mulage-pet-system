package com.petgrooming.pet_system.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 以寵物名稱搜尋時的結果，自動帶出所屬家長資訊。
 * displayLabel 附上品種、家長姓名與電話末四碼，同名寵物才分得出來。
 */
@Data
@Builder
public class PetSearchResponse {
    private Long petId;
    private String petName;
    private String petType;
    private String breed;
    private Long ownerId;
    private String ownerUsername;
    private String ownerName;
    private String ownerPhone;
    private String photoUrl; // 現場開單搜尋寵物時帶出照片供視覺核對
    private String nameWithBreed; // 例如：「小白-博美」
    private String displayLabel; // 例如：「小白-博美（家長：陳小明・電話末四碼 1234）」
}
