package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.ContractDocument;
import com.petgrooming.pet_system.dto.ContractRequest;
import com.petgrooming.pet_system.dto.StoreInfo;
import com.petgrooming.pet_system.exception.BusinessException;
import com.petgrooming.pet_system.model.ContractClinic;
import com.petgrooming.pet_system.model.StoreContract;
import com.petgrooming.pet_system.repository.StoreContractRepository;
import com.petgrooming.pet_system.utils.ContractInfo;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 定型化契約：條文是共用範本，店家資料與費用由各店設定，每次修改都是一個新版本。見 docs/adr/0023-store-contract.md。 */
@Service
@RequiredArgsConstructor
public class ContractService {

    private static final String PREVIEW_VERSION = "預覽";
    private static final int VERSION_MAX_LENGTH = 20;

    private final StoreContractRepository storeContractRepository;
    private final StoreProfileService storeProfileService;

    /** 目前使用的契約；店家還沒設定時是空的。 */
    @Transactional(readOnly = true)
    public Optional<ContractDocument> findCurrent() {
        return storeContractRepository.findFirstByOrderByIdDesc().map(ContractRenderer::render);
    }

    /** 顧客簽的那一版；早期沒有記錄版本的預約找不到。 */
    @Transactional(readOnly = true)
    public Optional<ContractDocument> find(String version) {
        return version == null || version.length() > VERSION_MAX_LENGTH ? Optional.empty()
                : storeContractRepository.findByVersion(version).map(ContractRenderer::render);
    }

    /**
     * 預約要簽的契約。
     *
     * @param readVersion 顧客在畫面上讀到的版本；跟目前版本不同時要重新閱讀，沒有帶時不檢查
     */
    @Transactional(readOnly = true)
    public ContractDocument getForSigning(String readVersion) {
        ContractDocument current = findCurrent()
                .orElseThrow(() -> new BusinessException("店家還沒有設定定型化契約，暫時不能預約"));
        if (readVersion != null && !readVersion.isBlank() && !readVersion.equals(current.version())) {
            throw new BusinessException("契約內容剛剛更新了，請重新整理頁面，閱讀後再簽名");
        }
        return current;
    }

    /** 歷來的版本，新的在前。 */
    @Transactional(readOnly = true)
    public List<StoreContract> listVersions() {
        return storeContractRepository.findAllByOrderByIdDesc();
    }

    /** 編輯頁的內容：目前的契約；還沒有契約時，先帶入店家設定裡有的資料。 */
    @Transactional(readOnly = true)
    public ContractRequest form(String siteUrl) {
        return storeContractRepository.findFirstByOrderByIdDesc().map(ContractService::toRequest)
                .orElseGet(() -> defaults(siteUrl));
    }

    private ContractRequest defaults(String siteUrl) {
        StoreInfo store = storeProfileService.current();
        String site = store.getWebsiteUrl() != null ? store.getWebsiteUrl() : siteUrl;
        return new ContractRequest(store.getLegalName(), null, null, store.getPhone(), null, null,
                store.getLineOfficialId(), store.getOpeningTime() + "–" + store.getClosingTime(), null, store.getAddress(),
                site + "/liff/contract.html", null, store.getPickupHours(), null, 0, true, List.of());
    }

    public ContractDocument preview(ContractRequest req) {
        return ContractRenderer.render(toContract(req, PREVIEW_VERSION, null));
    }

    /** 存成新的版本，之後的預約簽新版本；已經簽過的不變。 */
    @Transactional
    public StoreContract save(ContractRequest req, String username) {
        boolean unchanged = storeContractRepository.findFirstByOrderByIdDesc()
                .filter(current -> current.getTemplateVersion().equals(ContractInfo.VERSION))
                .map(ContractService::toRequest)
                .filter(current -> current.equals(toRequest(toContract(req, PREVIEW_VERSION, null))))
                .isPresent();
        if (unchanged) {
            throw new BusinessException("內容沒有變動，不需要存成新版本");
        }
        return storeContractRepository.save(toContract(req, nextVersion(), username));
    }

    /** 用日期當版本，同一天改第二次起加上序號。 */
    private String nextVersion() {
        String today = LocalDate.now().toString();
        String version = today;
        for (int i = 2; storeContractRepository.existsByVersion(version); i++) {
            version = today + "-" + i;
        }
        return version;
    }

    private StoreContract toContract(ContractRequest req, String version, String username) {
        return StoreContract.builder()
                .version(version).templateVersion(ContractInfo.VERSION)
                .shortName(storeProfileService.current().getShortName())
                .legalName(req.legalName().trim()).taxId(blankToNull(req.taxId())).ownerName(req.ownerName().trim())
                .phone(req.phone().trim()).email(blankToNull(req.email())).instagram(blankToNull(req.instagram()))
                .lineId(blankToNull(req.lineId())).businessHours(req.businessHours().trim())
                .closedDays(blankToNull(req.closedDays())).address(req.address().trim())
                .publicUrl(req.publicUrl().trim()).court(req.court().trim())
                .pickupHours(req.pickupHours()).lateFeePerHour(req.lateFeePerHour())
                .cancelFee(req.cancelFee()).cancelFeeCapped(req.cancelFeeCapped())
                .clinics(req.clinics().stream().map(clinic -> new ContractClinic(clinic.name().trim(),
                        clinic.phone().trim(), clinic.address().trim())).toList())
                .createdAt(LocalDateTime.now()).createdBy(username)
                .build();
    }

    private static ContractRequest toRequest(StoreContract c) {
        return new ContractRequest(c.getLegalName(), c.getTaxId(), c.getOwnerName(), c.getPhone(), c.getEmail(),
                c.getInstagram(), c.getLineId(), c.getBusinessHours(), c.getClosedDays(), c.getAddress(),
                c.getPublicUrl(), c.getCourt(), c.getPickupHours(), c.getLateFeePerHour(), c.getCancelFee(),
                c.isCancelFeeCapped(), c.getClinics().stream().map(clinic -> new ContractRequest.Clinic(clinic.getName(),
                        clinic.getPhone(), clinic.getAddress())).toList());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
