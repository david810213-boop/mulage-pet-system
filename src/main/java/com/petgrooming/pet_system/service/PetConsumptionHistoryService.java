package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 「這隻寵物是不是既有客戶（有已結帳消費紀錄，或店員標記系統上線前就來過）」的共用判斷邏輯，
 * 狗狗首次體驗優惠與「僅限既有客戶」項目限制（例如貓咪基礎保養）共用。
 */
@Service
@RequiredArgsConstructor
public class PetConsumptionHistoryService {

    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final PetRepository petRepository;

    /**
     * 這隻寵物（同一飼主 + 同寵物名）以前有沒有來消費過：系統裡有已結帳紀錄，或被標記為上線前的老客戶。
     *
     * @param excludeId 排除正在處理的這一筆本身（防呆用；不需要排除就傳 null）
     */
    public boolean hasPriorPaidService(Long personId, String petName, Long excludeId) {
        return hasPaidRecord(personId, petName, excludeId)
                || petRepository.existsByOwnerIdAndNameAndVisitedBeforeSystemTrue(personId, petName);
    }

    /** 只看系統裡有沒有已結帳的預約或現場開單，不看老客戶標記。 */
    public boolean hasPaidRecord(Long personId, String petName, Long excludeId) {
        boolean hasAppointment = appointmentRepository.findByUserIdAndPetNameAndPaidTrue(personId, petName)
                .stream()
                .anyMatch(a -> excludeId == null || !a.getId().equals(excludeId));
        if (hasAppointment) return true;

        return walkInOrderRepository.findByMemberIdAndPetNameAndPaidTrue(personId, petName)
                .stream()
                .anyMatch(w -> excludeId == null || !w.getId().equals(excludeId));
    }

    /** 反過來問「是不是既有客戶」，語意比 hasPriorPaidService 直觀，內部就是同一個查詢。 */
    public boolean isExistingCustomer(Long personId, String petName, Long excludeId) {
        return hasPriorPaidService(personId, petName, excludeId);
    }
}
