package com.petgrooming.pet_system.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 契約上的合作動物醫院：毛孩需要緊急就醫、顧客又沒有指定醫院時送往這裡。 */
@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ContractClinic {

    @Column(nullable = false, length = 40)
    private String name;

    @Column(nullable = false, length = 30)
    private String phone;

    @Column(nullable = false, length = 120)
    private String address;
}
