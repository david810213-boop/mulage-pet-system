package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.MemberTierRequest;
import com.petgrooming.pet_system.dto.MemberTierResponse;
import com.petgrooming.pet_system.dto.TopUpRulesResponse;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.WalletException;
import com.petgrooming.pet_system.model.MemberTier;
import com.petgrooming.pet_system.model.MemberTiers;
import com.petgrooming.pet_system.model.WalletPolicy;
import com.petgrooming.pet_system.repository.MemberTierRepository;
import com.petgrooming.pet_system.repository.WalletPolicyRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 會員卡等級與儲值規則的設定。取得、升級、到期的規則在 {@link WalletService}，見 docs/adr/0019-member-tier.md。 */
@Service
@RequiredArgsConstructor
public class MemberTierService {

    private final MemberTierRepository memberTierRepository;
    private final WalletPolicyRepository walletPolicyRepository;
    private final WalletRepository walletRepository;

    public MemberTiers tiers() {
        return new MemberTiers(memberTierRepository.findAll());
    }

    /** 管理頁：全部等級（含停用），附上目前持有的會員數。 */
    @Transactional(readOnly = true)
    public List<MemberTierResponse> listWithHolders() {
        return tiers().all().stream()
                .map(tier -> MemberTierResponse.from(tier, walletRepository.countByCardTier(tier.getCode()))).toList();
    }

    /** 顧客錢包頁與員工儲值頁顯示的規則。 */
    @Transactional(readOnly = true)
    public TopUpRulesResponse topUpRules() {
        return new TopUpRulesResponse(minTopUp(),
                tiers().available().stream().map(tier -> MemberTierResponse.from(tier, null)).toList());
    }

    public int minTopUp() {
        return walletPolicyRepository.findById(WalletPolicy.SINGLE_ID).orElseGet(WalletPolicy::new).getMinTopUp();
    }

    /** 回傳修改前的金額。 */
    @Transactional
    public int updateMinTopUp(int amount) {
        WalletPolicy policy = walletPolicyRepository.findById(WalletPolicy.SINGLE_ID).orElseGet(WalletPolicy::new);
        int before = policy.getMinTopUp();
        policy.setMinTopUp(amount);
        walletPolicyRepository.save(policy);
        return before;
    }

    @Transactional
    public MemberTier create(MemberTierRequest req) {
        MemberTier tier = MemberTier.builder()
                .code("T" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT)).build();
        return save(tier, req);
    }

    /** 回傳改了哪些內容，寫操作紀錄用。 */
    @Transactional
    public String update(Long id, MemberTierRequest req) {
        MemberTier tier = getTier(id);
        boolean termChanges = (tier.getValidMonths() == null) != (req.validMonths() == null);
        if (termChanges && walletRepository.countByCardTier(tier.getCode()) > 0) {
            // 沒有期限的卡沒有到期日，改成有期限會讓持有的會員立刻失效
            throw new WalletException("已經有會員持有「" + tier.getName() + "」，不能在有期限與無期限之間切換。"
                    + "請停用這個等級，再新增一個新的");
        }
        String before = describe(tier);
        String after = describe(save(tier, req));
        return before.equals(after) ? "內容沒有變動" : before + " → " + after;
    }

    /** 有會員持有的等級不能刪除，否則他們的折扣會消失；請改用停用。 */
    @Transactional
    public String delete(Long id) {
        MemberTier tier = getTier(id);
        long holders = walletRepository.countByCardTier(tier.getCode());
        if (holders > 0) {
            throw new WalletException("還有 " + holders + " 位會員持有「" + tier.getName() + "」，不能刪除，請改用停用");
        }
        memberTierRepository.delete(tier);
        return describe(tier);
    }

    private MemberTier save(MemberTier tier, MemberTierRequest req) {
        String name = req.name().trim();
        for (MemberTier other : tiers().all()) {
            if (Objects.equals(other.getId(), tier.getId())) {
                continue;
            }
            if (other.getName().equals(name)) {
                throw new WalletException(ErrorCode.CONFLICT, "已經有「" + name + "」這個等級了，請換一個名稱");
            }
            if (req.available() && other.isAvailable() && other.getMinAmount() == req.minAmount()) {
                throw new WalletException(ErrorCode.CONFLICT,
                        "「" + other.getName() + "」的門檻也是 $" + req.minAmount() + "，開放中的等級門檻不能相同");
            }
        }
        tier.setName(name);
        tier.setMinAmount(req.minAmount());
        tier.setDiscountPercent(req.discountPercent());
        tier.setBonus(req.bonus());
        tier.setValidMonths(req.validMonths());
        tier.setMemberPrice(req.memberPrice());
        tier.setRetailPercent(req.retailPercent());
        tier.setAvailable(req.available());
        return memberTierRepository.save(tier);
    }

    private MemberTier getTier(Long id) {
        return memberTierRepository.findById(id)
                .orElseThrow(() -> new WalletException(ErrorCode.NOT_FOUND, "找不到這個會員卡等級，可能已經被刪除"));
    }

    public static String describe(MemberTier tier) {
        return tier.getName() + "（門檻 $" + tier.getMinAmount()
                + "，服務 " + (tier.hasDiscount() ? tier.getDiscountPercent() + "%" : "無折扣")
                + "，贈 $" + tier.getBonus()
                + "，" + (tier.getValidMonths() == null ? "無期限" : tier.getValidMonths() + " 個月")
                + "，商品會員價" + (tier.isMemberPrice() ? "有" : "無")
                + "，商品 " + (tier.getRetailPercent() == null ? "無折扣" : tier.getRetailPercent() + "%")
                + "，" + (tier.isAvailable() ? "開放" : "停用") + "）";
    }
}
