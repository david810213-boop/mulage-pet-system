package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.annotation.CurrentUser;
import com.petgrooming.pet_system.annotation.RequireRole;
import com.petgrooming.pet_system.dto.AppointmentRequest;
import com.petgrooming.pet_system.dto.AppointmentResponse;
import com.petgrooming.pet_system.dto.GroomingItemResponse;
import com.petgrooming.pet_system.dto.PetResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.AppointmentService;
import com.petgrooming.pet_system.service.GroomingMenuFilter;
import com.petgrooming.pet_system.service.MobileViewHelper;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.PetService;
import com.petgrooming.pet_system.service.StoreSettingsService;
import com.petgrooming.pet_system.service.UserService;
import com.petgrooming.pet_system.service.interfaces.GroomingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 手機版代客預約：先在會員列表選會員，再選毛孩，最後選日期時段、項目，請顧客看契約並簽名。
 * 送出後跟網頁版代客預約走同一個 {@code AppointmentService.book}。
 */
@Controller
@RequestMapping("/m/appointments/book")
@RequireRole({ UserRole.ADMIN, UserRole.STAFF })
@RequiredArgsConstructor
public class MobileBookingController {

    private final UserService userService;
    private final PetService petService;
    private final GroomingService groomingItemService;
    private final GroomingMenuFilter groomingMenuFilter;
    private final AppointmentService appointmentService;
    private final OperationLogService operationLogService;
    private final StoreSettingsService storeSettingsService;
    private final MobileViewHelper view;

    @GetMapping
    public String form(@RequestParam(required = false) String forUsername,
            @RequestParam(required = false) Long petId,
            Model model,
            RedirectAttributes redirectAttributes,
            @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        User member = findMember(forUsername);
        if (member == null) {
            if (forUsername != null && !forUsername.isBlank()) {
                redirectAttributes.addFlashAttribute("toastError", "找不到這位會員");
            }
            return "redirect:/m/members?pick=book";
        }
        List<PetResponse> pets = petService.getMyPets(member.getUsername());
        PetResponse pet = pickPet(pets, petId);
        fillModel(model, user, member, pets, pet, defaultSelection(pet));
        return "m/book";
    }

    @PostMapping
    public String submit(@Valid @ModelAttribute AppointmentRequest req,
            BindingResult bindingResult,
            @RequestParam String forUsername,
            Model model,
            RedirectAttributes redirectAttributes,
            @CurrentUser User user) {
        if (user == null) {
            return "redirect:/auth/login";
        }
        User member = findMember(forUsername);
        if (member == null) {
            redirectAttributes.addFlashAttribute("toastError", "找不到這位會員");
            return "redirect:/m/members?pick=book";
        }

        String error;
        if (bindingResult.hasErrors()) {
            error = bindingResult.getAllErrors().stream()
                    .findFirst()
                    .map(e -> e.getDefaultMessage())
                    .orElse("表單資料有誤，請確認後再送出");
        } else {
            try {
                AppointmentResponse res = appointmentService.book(req, member.getUsername(), true, user.getUsername());
                operationLogService.log(user, "APPOINTMENT", "BOOK",
                        "預約 " + res.getAppointmentCode(),
                        "代客建立（" + displayName(member) + "）：" + res.getPetName() + "（手機版）");
                redirectAttributes.addFlashAttribute("toast",
                        res.getStatus() == AppointmentStatus.AWAITING_DEPOSIT
                                ? "已建立預約，待顧客付訂金"
                                : "已建立預約，已確認並通知顧客（有綁定 LINE 時）");
                return "redirect:/m/appointments/" + res.getId();
            } catch (IllegalArgumentException | IllegalStateException e) {
                error = e.getMessage();
            }
        }

        // 送出失敗：留在原頁，日期與已勾的項目保留，只需要重選時段、重新簽名
        List<PetResponse> pets = petService.getMyPets(member.getUsername());
        PetResponse pet = pickPet(pets, req.getPetId());
        fillModel(model, user, member, pets, pet,
                req.getSelectedItems() != null ? Set.copyOf(req.getSelectedItems()) : Set.of());
        model.addAttribute("bookDate", req.getDate());
        model.addAttribute("photoConsent", Boolean.TRUE.equals(req.getPhotoShareConsent()));
        model.addAttribute("toastError", error);
        return "m/book";
    }

    private void fillModel(Model model, User user, User member, List<PetResponse> pets,
            PetResponse pet, Collection<String> preselected) {
        model.addAttribute("user", user);
        model.addAttribute("forUsername", member.getUsername());
        model.addAttribute("memberName", displayName(member));
        model.addAttribute("pets", pets);
        model.addAttribute("pet", pet);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("activeTab", "appointments");
        if (pet == null) {
            return;
        }
        String petType = pet.getPetType() != null ? pet.getPetType().name() : null;
        boolean isExisting = Boolean.TRUE.equals(pet.getIsExistingCustomer());
        List<GroomingItemResponse> all = groomingItemService.getAllItems();
        List<GroomingItemResponse> items = groomingMenuFilter.withLockedCombo(
                groomingMenuFilter.filterForPetShape(all, isExisting, petType, pet), all, pet);
        model.addAttribute("species", view.speciesKey(petType));
        model.addAttribute("petInitial", view.initial(pet.getName(), "?"));
        model.addAttribute("mainItems", items.stream().filter(i -> !GroomingMenuFilter.isOtherAddon(i)).toList());
        model.addAttribute("otherItems", items.stream().filter(GroomingMenuFilter::isOtherAddon).toList());
        model.addAttribute("preselected", preselected);
        model.addAttribute("lockedCodes", groomingMenuFilter.lockedComboCodes(pet));
        model.addAttribute("weightMissing", groomingMenuFilter.needsWeight(petType, pet));
        model.addAttribute("companySignatureImage", storeSettingsService.getCompanySignatureImage());
    }

    /** 預設勾選：依體型建議的洗澡項目，加上固定組合裡的項目（跟網頁版代客預約相同）。 */
    private Set<String> defaultSelection(PetResponse pet) {
        if (pet == null) {
            return Set.of();
        }
        Set<String> codes = groomingMenuFilter.lockedComboCodes(pet);
        if (pet.getRecommendedItemCodes() != null) {
            codes.addAll(pet.getRecommendedItemCodes());
        }
        return codes;
    }

    private User findMember(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        try {
            return userService.getUserEntityByUsername(username);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 只有一隻毛孩時直接選好；有指定時只接受這位會員自己的毛孩。 */
    private static PetResponse pickPet(List<PetResponse> pets, Long petId) {
        if (petId != null) {
            return pets.stream().filter(p -> petId.equals(p.getId())).findFirst().orElse(null);
        }
        return pets.size() == 1 ? pets.get(0) : null;
    }

    private static String displayName(User u) {
        return u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName();
    }
}
