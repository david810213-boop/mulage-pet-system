package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.PetHistoryView;
import com.petgrooming.pet_system.dto.ShampooFormulaView;
import com.petgrooming.pet_system.model.PetGroomingNote;
import com.petgrooming.pet_system.repository.PetGroomingNoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** 一隻毛孩的過往紀錄（美容紀錄＋洗劑配方），給手機版預約詳情的彈窗用。查詢條數固定，不隨紀錄增加。 */
@Service
@RequiredArgsConstructor
public class PetHistoryService {

    /** 每一類最多列出的筆數。 */
    public static final int LIMIT = 10;

    private final PetGroomingNoteRepository petGroomingNoteRepository;
    private final GroomingNotePhotoService groomingNotePhotoService;
    private final ShampooFormulaService shampooFormulaService;

    /**
     * @param petId         毛孩檔案 id；null 表示找不到檔案，只列洗劑配方
     * @param ownerUsername 飼主帳號
     * @param petName       毛孩名字（洗劑配方記在預約／現場單上，以名字對應）
     */
    @Transactional(readOnly = true)
    public PetHistoryView forPet(Long petId, String ownerUsername, String petName) {
        List<PetHistoryView.GroomingNoteView> notes = List.of();
        if (petId != null) {
            List<PetGroomingNote> recent =
                    petGroomingNoteRepository.findRecentWithStaff(petId, PageRequest.of(0, LIMIT));
            Map<Long, List<String>> photos = groomingNotePhotoService.allPhotoUrlsByNoteId(recent);
            notes = recent.stream()
                    .map(n -> new PetHistoryView.GroomingNoteView(n.getServiceDate(),
                            n.getStaff() != null ? n.getStaff().getName() : null, n.getNote(),
                            photos.getOrDefault(n.getId(), List.of())))
                    .toList();
        }
        List<ShampooFormulaView> formulas = ownerUsername == null || petName == null ? List.of()
                : shampooFormulaService.historyByPetName(ownerUsername).getOrDefault(petName, List.of())
                        .stream().limit(LIMIT).toList();
        return new PetHistoryView(notes, formulas);
    }
}
