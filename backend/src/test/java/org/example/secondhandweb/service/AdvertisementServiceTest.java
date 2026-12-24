package org.example.secondhandweb.service;

import org.example.secondhandweb.Repository.AdvertisementRepository;
import org.example.secondhandweb.Repository.AttributeRulesRepository;
import org.example.secondhandweb.Repository.CategoryRepository;
import org.example.secondhandweb.Repository.UserRepository;
import org.example.secondhandweb.dto.AdSearchDTO;
import org.example.secondhandweb.dto.AdvertisementDetailDTO;
import org.example.secondhandweb.exception.BadRequestException;
import org.example.secondhandweb.exception.ForbiddenException;
import org.example.secondhandweb.exception.NotFoundException;
import org.example.secondhandweb.model.Advertisement;
import org.example.secondhandweb.model.AttributeRule;
import org.example.secondhandweb.model.Category;
import org.example.secondhandweb.model.User;
import org.example.secondhandweb.myEnum.AdStatus;
import org.example.secondhandweb.service.AdvertisementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
//import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdvertisementServiceTest{

    @Mock
    private AdvertisementRepository advertisementRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private AttributeRulesRepository attributeRulesRepository;

    @InjectMocks
    private AdvertisementService advertisementService;

    private Advertisement validAd;
    private User validUser;

    @BeforeEach
    void setUp() {
        validAd = new Advertisement();
        validAd.setTitle("Used Laptop");
        validAd.setPrice(1000);
        validAd.setCategoryId("cat-1");
        validAd.setSpecificAttributes(new HashMap<>());

        validUser = new User();
        validUser.setId("user-1");
        validUser.setEnabled(true);
    }

    // ---------- 1. HAPPY PATH ----------

    @Test
    void createNewAdvertisement_shouldSaveAdWithCorrectDefaults() {
        // Arrange
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));
        when(attributeRulesRepository.findByCategoryId("cat-1")).thenReturn(Collections.emptyList());

        List<String> imageUrls = List.of("img1.jpg", "img2.jpg");

        // Act
        Advertisement result = advertisementService.createNewAdvertisement(validAd, imageUrls, "user-1");

        // Assert (state)
        assertThat(result.getStatus()).isEqualTo(AdStatus.PENDING_REVIEW);
        assertThat(result.getCreatedAt()).isNotNull();
        assertThat(result.getId()).isNotBlank();
        assertThat(result.getOwnerId()).isEqualTo("user-1");
       // assertThat(result.getImageUrls()).containsExactlyElementsOf(imageUrls);

        // Verify (interaction)
        verify(advertisementRepository).save(validAd);
    }

    // ---------- 2. USER VALIDATION ----------

    @Test
    void createNewAdvertisement_whenUserNotFound_shouldThrowUserNotFound() {
        when(userRepository.findByID("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "ghost")
        ).isInstanceOf(NotFoundException.UserNotFoundException.class)
                .hasMessageContaining("کاربر وجود ندارد");

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void createNewAdvertisement_whenUserBanned_shouldThrowUserBanned() {
        validUser.setEnabled(false);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(ForbiddenException.UserBannedException.class)
                .hasMessageContaining("کاربر مسدود است");

        verify(advertisementRepository, never()).save(any());
    }

    // ---------- 3. INPUT VALIDATION ----------

    @Test
    void createNewAdvertisement_whenPriceIsNegative_shouldThrowPriceNegative() {
        validAd.setPrice(-10);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(BadRequestException.PriceNegativeException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void createNewAdvertisement_whenTitleIsNull_shouldThrowTitleInvalid() {
        validAd.setTitle(null);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(BadRequestException.TitleInvalidException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void createNewAdvertisement_whenTitleIsBlank_shouldThrowTitleInvalid() {
        validAd.setTitle("   ");
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(BadRequestException.TitleInvalidException.class);
    }

    @Test
    void createNewAdvertisement_whenCategoryDoesNotExist_shouldThrowInvalidCategory() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(BadRequestException.InvalidCategoryIdException.class)
                .hasMessageContaining("دسته بندی وجود ندارد");

        verify(advertisementRepository, never()).save(any());
    }

    // ---------- 4. SPECIFIC ATTRIBUTE RULES ----------

    @Test
    void createNewAdvertisement_whenRequiredAttributeMissing_shouldThrowIllegalArgument() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));

        AttributeRule requiredRule = new AttributeRule();
        requiredRule.setAttributeName("brand");
        requiredRule.setRequired(true);
        when(attributeRulesRepository.findByCategoryId("cat-1"))
                .thenReturn(List.of(requiredRule));

        // validAd.specificAttributes is empty, so "brand" is missing
        assertThatThrownBy(() ->
                advertisementService.createNewAdvertisement(validAd, List.of(), "user-1")
        ).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("brand");

        verify(advertisementRepository, never()).save(any());
    }


    /// ////////////////////////////////////// Update Ad Test
    // Helper setup for update tests
    private Advertisement existingAd;
    private Advertisement updatedAd;

    @BeforeEach
    void setUpUpdate() {
        existingAd = new Advertisement();
        existingAd.setId("ad-1");
        existingAd.setOwnerId("user-1");
        existingAd.setTitle("Old Title");
        existingAd.setDescription("Old Desc");
        existingAd.setPrice(100);
        existingAd.setCity("OldCity");
        existingAd.setCategoryId("cat-1");
        existingAd.setStatus(AdStatus.ACTIVE);
        existingAd.setImageUrls(List.of("old.jpg"));
        Map<String, String> oldAttrs = new HashMap<>();
        oldAttrs.put("brand", "OldBrand");
        existingAd.setSpecificAttributes(oldAttrs);

        updatedAd = new Advertisement();
        updatedAd.setId("ad-1");
        updatedAd.setTitle("New Title");
        updatedAd.setDescription("New Desc");
        updatedAd.setPrice(200);
        updatedAd.setCity("NewCity");
        updatedAd.setCategoryId("cat-1");
        updatedAd.setImageUrls(List.of("new1.jpg", "new2.jpg"));
        Map<String, String> newAttrs = new HashMap<>();
        newAttrs.put("brand", "NewBrand");
        updatedAd.setSpecificAttributes(newAttrs);
    }

// ---------- 1. HAPPY PATH ----------

    @Test
    void updateOwnAdvertisement_shouldUpdateAllFieldsAndResetStatusToPending() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));
        when(attributeRulesRepository.findByCategoryId("cat-1")).thenReturn(Collections.emptyList());

        boolean result = advertisementService.updateOwnAdvertisement("user-1", updatedAd);

        assertThat(result).isTrue();
        assertThat(existingAd.getTitle()).isEqualTo("New Title");
        assertThat(existingAd.getDescription()).isEqualTo("New Desc");
        assertThat(existingAd.getPrice()).isEqualTo(200);
        assertThat(existingAd.getCity()).isEqualTo("NewCity");
        assertThat(existingAd.getCategoryId()).isEqualTo("cat-1");
        assertThat(existingAd.getImageUrls()).containsExactly("new1.jpg", "new2.jpg");
        assertThat(existingAd.getSpecificAttributes()).containsEntry("brand", "NewBrand");
        assertThat(existingAd.getStatus()).isEqualTo(AdStatus.PENDING_REVIEW); // critical!
        verify(advertisementRepository).save(existingAd);
    }

// ---------- 2. PARTIAL UPDATE / NULL PRESERVATION ----------

    @Test
    void updateOwnAdvertisement_whenImageUrlsIsNull_shouldPreserveOldImages() {
        updatedAd.setImageUrls(null);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));
        when(attributeRulesRepository.findByCategoryId("cat-1")).thenReturn(Collections.emptyList());

        advertisementService.updateOwnAdvertisement("user-1", updatedAd);

        assertThat(existingAd.getImageUrls()).containsExactly("old.jpg");
        verify(advertisementRepository).save(existingAd);
    }

    @Test
    void updateOwnAdvertisement_whenSpecificAttributesIsNull_shouldPreserveOldAttributes() {
        updatedAd.setSpecificAttributes(null);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));
        when(attributeRulesRepository.findByCategoryId("cat-1")).thenReturn(Collections.emptyList());

        advertisementService.updateOwnAdvertisement("user-1", updatedAd);

        assertThat(existingAd.getSpecificAttributes()).containsEntry("brand", "OldBrand");
        verify(advertisementRepository).save(existingAd);
    }

// ---------- 3. USER VALIDATION ----------

    @Test
    void updateOwnAdvertisement_whenUserNotFound_shouldThrowUserNotFound() {
        when(userRepository.findByID("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("ghost", updatedAd))
                .isInstanceOf(NotFoundException.UserNotFoundException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void updateOwnAdvertisement_whenUserBanned_shouldThrowUserBanned() {
        validUser.setEnabled(false);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(ForbiddenException.UserBannedException.class);

        verify(advertisementRepository, never()).save(any());
    }

// ---------- 4. AUTHORIZATION / OWNERSHIP ----------

    @Test
    void updateOwnAdvertisement_whenUserIsNotOwner_shouldThrowNoAccess() {
        when(userRepository.findByID("user-2")).thenReturn(Optional.of(validUser)); // valid user
        existingAd.setOwnerId("user-1"); // owned by someone else
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-2", updatedAd))
                .isInstanceOf(ForbiddenException.NoAccessException.class)
                .hasMessageContaining("اجازه دسترسی");

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void updateOwnAdvertisement_whenAdNotFound_shouldThrowAdvertisementNotFound() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(NotFoundException.AdvertisementNotFoundException.class);

        verify(advertisementRepository, never()).save(any());
    }

// ---------- 5. INPUT VALIDATION ----------

    @Test
    void updateOwnAdvertisement_whenUpdatedAdIsNull_shouldThrowIllegalArgument() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", null))
                .isInstanceOf(IllegalArgumentException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void updateOwnAdvertisement_whenTitleIsBlank_shouldThrowTitleInvalid() {
        updatedAd.setTitle("   ");
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(BadRequestException.TitleInvalidException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void updateOwnAdvertisement_whenPriceIsNegative_shouldThrowPriceNegative() {
        updatedAd.setPrice(-5);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(BadRequestException.PriceNegativeException.class);

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void updateOwnAdvertisement_whenCategoryNotFound_shouldThrowInvalidCategory() {
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(BadRequestException.InvalidCategoryIdException.class);

        verify(advertisementRepository, never()).save(any());
    }

// ---------- 6. REQUIRED ATTRIBUTE RULES ----------

    @Test
    void updateOwnAdvertisement_whenRequiredAttributeMissing_shouldThrowIllegalArgument() {
        updatedAd.setSpecificAttributes(new HashMap<>()); // missing "brand"
        AttributeRule requiredRule = new AttributeRule();
        requiredRule.setAttributeName("brand");
        requiredRule.setRequired(true);

        when(userRepository.findByID("user-1")).thenReturn(Optional.of(validUser));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(new Category()));
        when(attributeRulesRepository.findByCategoryId("cat-1")).thenReturn(List.of(requiredRule));

        assertThatThrownBy(() -> advertisementService.updateOwnAdvertisement("user-1", updatedAd))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("brand");

        verify(advertisementRepository, never()).save(any());
    }

    // ---------- getVerifiedAdvertisement ----------

    @Test
    void getVerifiedAdvertisement_whenAdIdIsValidAndOwnerMatches_shouldReturnAd() {
        existingAd.setId("ad-1");
        existingAd.setOwnerId("user-1");
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        Advertisement result = advertisementService.getVerifiedAdvertisement("ad-1", "user-1");

        assertThat(result).isSameAs(existingAd);
        verify(advertisementRepository).findByID("ad-1");
    }

    @Test
    void getVerifiedAdvertisement_whenAdIdIsNull_shouldThrowInvalidAdvertisementId() {
        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement(null, "user-1"))
                .isInstanceOf(BadRequestException.InvalidAdvertisementIdException.class)
                .hasMessageContaining("شناسه اگهی نامعتبر است");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getVerifiedAdvertisement_whenAdIdIsEmpty_shouldThrowInvalidAdvertisementId() {
        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement("", "user-1"))
                .isInstanceOf(BadRequestException.InvalidAdvertisementIdException.class);

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getVerifiedAdvertisement_whenAdIdIsBlank_shouldThrowInvalidAdvertisementId() {
        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement("   ", "user-1"))
                .isInstanceOf(BadRequestException.InvalidAdvertisementIdException.class);

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getVerifiedAdvertisement_whenAdDoesNotExist_shouldThrowAdvertisementNotFound() {
        when(advertisementRepository.findByID("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement("missing", "user-1"))
                .isInstanceOf(NotFoundException.AdvertisementNotFoundException.class)
                .hasMessageContaining("آگهی یافت نشد");

        verify(advertisementRepository).findByID("missing");
    }

    @Test
    void getVerifiedAdvertisement_whenUserIsNotOwner_shouldThrowNoAccess() {
        existingAd.setId("ad-1");
        existingAd.setOwnerId("user-1");
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement("ad-1", "user-2"))
                .isInstanceOf(ForbiddenException.NoAccessException.class)
                .hasMessageContaining("اجازه دسترسی");

        verify(advertisementRepository).findByID("ad-1");
    }

    @Test
    void getVerifiedAdvertisement_whenUserIdIsNull_shouldThrowNoAccess() {
        existingAd.setId("ad-1");
        existingAd.setOwnerId("user-1");
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(existingAd));

        // ownerId.equals(null) → false → !false → true → NoAccessException
        assertThatThrownBy(() -> advertisementService.getVerifiedAdvertisement("ad-1", null))
                .isInstanceOf(ForbiddenException.NoAccessException.class);
    }

    // ---------- helpers for getActiveAdvertisementDetail ----------

    private Advertisement makeAd(String id, String ownerId, AdStatus status) {
        Advertisement ad = new Advertisement();
        ad.setId(id);
        ad.setOwnerId(ownerId);
        ad.setTitle("Laptop");
        ad.setDescription("Good condition");
        ad.setPrice(1500);
        ad.setCity("Tehran");
        ad.setCategoryId("cat-1");
        ad.setImageUrls(List.of("a.jpg", "b.jpg"));
        ad.setCreatedAt(LocalDateTime.of(2025, 1, 1, 10, 0));
        ad.setStatus(status);
        Map<String, String> attrs = new HashMap<>();
        attrs.put("brand", "Dell");
        ad.setSpecificAttributes(attrs);
        return ad;
    }

    private User makeUser(String id, String username, String role, boolean enabled) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setRole(role);
        u.setEnabled(enabled);
        return u;
    }

    private Category makeCategory(String id, String name) {
        Category c = new Category();
        c.setId(id);
        c.setName(name);
        return c;
    }

    // ---------- 1. HAPPY PATH: GUEST VIEWING ACTIVE AD ----------

    @Test
    void getActiveAdvertisementDetail_guestViewingActiveAd_shouldReturnFullyMappedDto() {
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);
        User seller = makeUser("owner-1", "sara", "USER", true);

        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));
        when(userRepository.findByID("owner-1")).thenReturn(Optional.of(seller));
        when(categoryRepository.findByID("cat-1")).thenReturn(Optional.of(makeCategory("cat-1", "Electronics")));
        when(attributeRulesRepository.findByCategoryId("cat-1"))
                .thenReturn(List.of(requiredRule("brand")));

        AdvertisementDetailDTO dto = advertisementService.getActiveAdvertisementDetail("ad-1", null);

        assertThat(dto.getId()).isEqualTo("ad-1");
        assertThat(dto.getTitle()).isEqualTo("Laptop");
        assertThat(dto.getDescription()).isEqualTo("Good condition");
        assertThat(dto.getPrice()).isEqualTo(1500);
        assertThat(dto.getCity()).isEqualTo("Tehran");
        assertThat(dto.getCategoryId()).isEqualTo("cat-1");
        assertThat(dto.getImageUrls()).containsExactly("a.jpg", "b.jpg");
        assertThat(dto.getCreatedAt()).isEqualTo(LocalDateTime.of(2025, 1, 1, 10, 0));
        assertThat(dto.getOwnerId()).isEqualTo("owner-1");
        assertThat(dto.getOwnerUsername()).isEqualTo("sara");
        assertThat(dto.getSellerRating()).isEqualTo(seller.getAverageRating());
        assertThat(dto.isOwner()).isFalse();               // guest is not owner
        assertThat(dto.getCategoryName()).isEqualTo("Electronics");
        assertThat(dto.getCategoryRules()).hasSize(1);

    }

    private AttributeRule requiredRule(String name) {
        AttributeRule r = new AttributeRule();
        r.setAttributeName(name);
        r.setRequired(true);
        return r;
    }

    // ---------- helpers ----------

    private User adminUser() {
        return makeUser("admin-1", "boss", "ADMIN", true);
    }

// ---------- 1. HAPPY PATH ----------

    @Test
    void approveAdvertisement_adminApprovesPendingAd_shouldSetActiveAndSave() {
        User admin = adminUser();
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.PENDING_REVIEW);

        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(admin));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        advertisementService.approveAdvertisement("ad-1", "admin-1");

        assertThat(ad.getStatus()).isEqualTo(AdStatus.ACTIVE);
        verify(advertisementRepository).save(ad);
    }

// ---------- 2. AUTHORIZATION MATRIX ----------

    @Test
    void approveAdvertisement_whenUserNotFound_shouldThrowAndNeverTouchAdRepo() {
        when(userRepository.findByID("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.approveAdvertisement("ad-1", "ghost"))
                .isInstanceOf(NotFoundException.UserNotFoundException.class)
                .hasMessageContaining("کاربر یافت نشد");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void approveAdvertisement_whenAdminIsBanned_shouldThrowAndNeverTouchAdRepo() {
        User bannedAdmin = makeUser("admin-1", "boss", "ADMIN", false);
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(bannedAdmin));

        assertThatThrownBy(() -> advertisementService.approveAdvertisement("ad-1", "admin-1"))
                .isInstanceOf(ForbiddenException.UserBannedException.class)
                .hasMessageContaining("مسدود");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void approveAdvertisement_whenUserIsNotAdmin_shouldThrowNoAccessAndNeverTouchAdRepo() {
        User regular = makeUser("user-1", "ali", "USER", true);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(regular));

        assertThatThrownBy(() -> advertisementService.approveAdvertisement("ad-1", "user-1"))
                .isInstanceOf(ForbiddenException.NoAccessException.class)
                .hasMessageContaining("فقط ادمین");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void approveAdvertisement_whenUserRoleIsNull_shouldThrowNoAccess() {
        // "ADMIN".equals(null) → false → treated as non-admin, no NPE
        User roleless = makeUser("user-1", "ali", null, true);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(roleless));

        assertThatThrownBy(() -> advertisementService.approveAdvertisement("ad-1", "user-1"))
                .isInstanceOf(ForbiddenException.NoAccessException.class);

        verifyNoInteractions(advertisementRepository);
    }

// ---------- 3. AD MISSING ----------

    @Test
    void approveAdvertisement_whenAdNotFound_shouldThrowAdvertisementNotFound() {
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.approveAdvertisement("missing", "admin-1"))
                .isInstanceOf(NotFoundException.AdvertisementNotFoundException.class)
                .hasMessageContaining("اکهی یافت نشد");

        verify(advertisementRepository, never()).save(any());
    }

// ---------- 4. DOCUMENTED EDGE BEHAVIOR ----------

    @Test
    void approveAdvertisement_approvingAlreadyActiveAd_shouldBeIdempotent() {
        // No status precondition in the method → re-approving is safe and stays ACTIVE
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);

        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        advertisementService.approveAdvertisement("ad-1", "admin-1");

        assertThat(ad.getStatus()).isEqualTo(AdStatus.ACTIVE);
        verify(advertisementRepository).save(ad);
    }

    @Test
    void approveAdvertisement_approvingRejectedAd_shouldStillActivateIt() {
        // Documents current behavior: no workflow guard — REJECTED → ACTIVE is allowed.
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.REJECTED);

        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        advertisementService.approveAdvertisement("ad-1", "admin-1");

        assertThat(ad.getStatus()).isEqualTo(AdStatus.ACTIVE);
        verify(advertisementRepository).save(ad);
    }

    @Test
    void approveAdvertisement_whenAdIdIsNull_shouldThrowAdvertisementNotFound() {
        // No pre-validation of advertisementId → null flows to repo → not found
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID(null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.approveAdvertisement(null, "admin-1"))
                .isInstanceOf(NotFoundException.AdvertisementNotFoundException.class);

        verify(advertisementRepository, never()).save(any());
    }

    // ---------- 1. HAPPY PATH ----------

    @Test
    void rejectAdvertisement_adminRejectsPendingAd_shouldSetRejectedAddReasonAndSave() {
        User admin = adminUser();
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.PENDING_REVIEW);

        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(admin));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        boolean result = advertisementService.rejectAdvertisement("ad-1", "تصاویر نامناسب", "admin-1");

        assertThat(result).isTrue();
        assertThat(ad.getStatus()).isEqualTo(AdStatus.REJECTED);
        // NOTE: adjust getter name to match your Advertisement model
        // e.g. getRejectionReasons() / getRejectionReason() / getRejectionReasonList()
        assertThat(ad.getRejectionReason()).contains("تصاویر نامناسب");
        verify(advertisementRepository).save(ad);

    }

// ---------- 2. ADMIN AUTHORIZATION ----------

    @Test
    void rejectAdvertisement_whenAdminNotFound_shouldThrowAndNeverTouchAdRepo() {
        when(userRepository.findByID("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "reason", "ghost")
        ).isInstanceOf(NotFoundException.UserNotFoundException.class)
                .hasMessageContaining("کاربر یافت نشد");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void rejectAdvertisement_whenUserIsNotAdmin_shouldThrowAndNeverTouchAdRepo() {
        User regular = makeUser("user-1", "ali", "USER", true);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(regular));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "reason", "user-1")
        ).isInstanceOf(ForbiddenException.NoAccessException.class)
                .hasMessageContaining("فقط ادمین");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void rejectAdvertisement_whenAdminRoleIsNull_shouldThrowNoAccess() {
        // "ADMIN".equals(null) → false, no NPE
        User roleless = makeUser("user-1", "ali", null, true);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(roleless));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "reason", "user-1")
        ).isInstanceOf(ForbiddenException.NoAccessException.class);

        verifyNoInteractions(advertisementRepository);
    }

// ---------- 3. REJECTION REASON VALIDATION ----------

    @Test
    void rejectAdvertisement_whenReasonIsBlank_shouldThrowIllegalArgumentAndNeverTouchAdRepo() {
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "   ", "admin-1")
        ).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("دلیل رد");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void rejectAdvertisement_whenReasonIsEmpty_shouldThrowIllegalArgument() {
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "", "admin-1")
        ).isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void rejectAdvertisement_whenReasonIsNull_shouldThrowNullPointerException() {
        // DOCUMENTS A BUG: rejectReason.trim() is not null-safe.
        // If this test is updated to expect IllegalArgumentException, the bug was fixed.
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", null, "admin-1")
        ).isInstanceOf(NullPointerException.class);

        verifyNoInteractions(advertisementRepository);
    }

// ---------- 4. AD EXISTENCE & STATUS PRECONDITION ----------

    @Test
    void rejectAdvertisement_whenAdNotFound_shouldThrowAdvertisementNotFound() {
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("missing", "reason", "admin-1")
        ).isInstanceOf(NotFoundException.AdvertisementNotFoundException.class)
                .hasMessageContaining("آگهی وجود ندارد");

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void rejectAdvertisement_whenAdIsActive_shouldThrowAdvertisementStatusException() {
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "reason", "admin-1")
        ).isInstanceOf(BadRequestException.AdvertisementStatusException.class)
                .hasMessageContaining("ACTIVE");

        verify(advertisementRepository, never()).save(any());
    }

    @Test
    void rejectAdvertisement_whenAdIsSold_shouldThrowAdvertisementStatusException() {
        // Same equivalence class as ACTIVE — one representative non-pending status is enough
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.SOLD);
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement("ad-1", "reason", "admin-1")
        ).isInstanceOf(BadRequestException.AdvertisementStatusException.class)
                .hasMessageContaining("SOLD");
    }

// ---------- 5. IDEMPOTENCY ----------

    @Test
    void rejectAdvertisement_whenAlreadyRejected_shouldReturnTrueWithoutSavingOrDuplicatingReason() {
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.REJECTED);
        int reasonCountBefore = ad.getRejectionReason() == null ? 0 : ad.getRejectionReason().length();

        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID("ad-1")).thenReturn(Optional.of(ad));

        boolean result = advertisementService.rejectAdvertisement("ad-1", "another reason", "admin-1");

        assertThat(result).isTrue();
        assertThat(ad.getStatus()).isEqualTo(AdStatus.REJECTED);
        // Key idempotency assertions: no second save, no duplicate reason
        verify(advertisementRepository, never()).save(any());
        if (ad.getRejectionReason() != null) {
            assertThat(ad.getRejectionReason()).hasSize(reasonCountBefore);
        }
    }

// ---------- 6. DOCUMENTED EDGE BEHAVIOR ----------

    @Test
    void rejectAdvertisement_whenAdIdIsNull_shouldThrowAdvertisementNotFound() {
        // No pre-validation of advertisementId → null flows to repo → not found
        when(userRepository.findByID("admin-1")).thenReturn(Optional.of(adminUser()));
        when(advertisementRepository.findByID(null)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                advertisementService.rejectAdvertisement(null, "reason", "admin-1")
        ).isInstanceOf(NotFoundException.AdvertisementNotFoundException.class);

        verify(advertisementRepository, never()).save(any());
    }

    // ---------- 1. HAPPY PATH: filters, ACTIVE status, pageable pass-through, owner enrichment ----------

    @Test
    void searchAndFilterActiveAds_shouldPassFiltersAndActiveStatusToRepositoryAndEnrichOwnerName() {
        String keyword = "laptop";
        String categoryId = "cat-1";
        String city = "Tehran";
        BigDecimal minPrice = new BigDecimal("100");
        BigDecimal maxPrice = new BigDecimal("2000");
        Pageable pageable = PageRequest.of(0, 10);

        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);
        User owner = makeUser("owner-1", "sara", "USER", true);

        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(ad), pageable, 1));
        // NOTE: service calls findById (lowercase d) here — not findByID
        when(userRepository.findById("owner-1")).thenReturn(Optional.of(owner));

        Page<AdSearchDTO> result = advertisementService.searchAndFilterActiveAds(
                keyword, categoryId, city, minPrice, maxPrice, pageable);

        verify(advertisementRepository).searchActiveAds(
                eq(AdStatus.ACTIVE),
                eq(keyword),
                eq(categoryId),
                eq(city),
                eq(minPrice),
                eq(maxPrice),
                same(pageable)
        );

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).hasSize(1);
        // adjust getter name to match your AdSearchDTO (e.g. getOwnerUsername(), getUsername())
        assertThat(result.getContent().get(0).getOwnerUsername()).isEqualTo("sara");
    }

// ---------- 2. NORMALIZATION CONTRACT ----------

    @Test
    void searchAndFilterActiveAds_whenStringFiltersAreNullEmptyOrBlank_shouldPassNullToRepository() {
        Pageable pageable = PageRequest.of(0, 10);
        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.<Advertisement>empty(pageable));

        advertisementService.searchAndFilterActiveAds("   ", "", null, null, null, pageable);

        verify(advertisementRepository).searchActiveAds(
                eq(AdStatus.ACTIVE),
                isNull(),
                isNull(),
                isNull(),
                isNull(),
                isNull(),
                same(pageable)
        );
    }

    @Test
    void searchAndFilterActiveAds_shouldNormalizeEachStringFilterIndependently() {
        Pageable pageable = PageRequest.of(0, 5);
        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.<Advertisement>empty(pageable));

        advertisementService.searchAndFilterActiveAds("laptop", "   ", null, BigDecimal.ZERO, null, pageable);

        verify(advertisementRepository).searchActiveAds(
                eq(AdStatus.ACTIVE),
                eq("laptop"),
                isNull(),        // blank category → null
                isNull(),        // null city stays null
                eq(BigDecimal.ZERO),
                isNull(),
                same(pageable)
        );
    }

    @Test
    void searchAndFilterActiveAds_nonBlankKeywordIsNotTrimmed_characterizationTest() {
        // Documents current behavior: nullIfBlank returns non-blank values unchanged.
        // If this fails later, someone added trimming — update the test deliberately.
        Pageable pageable = PageRequest.of(0, 10);
        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.<Advertisement>empty(pageable));

        advertisementService.searchAndFilterActiveAds("  laptop  ", null, null, null, null, pageable);

        verify(advertisementRepository).searchActiveAds(
                eq(AdStatus.ACTIVE),
                eq("  laptop  "), // NOT trimmed
                isNull(),
                isNull(),
                isNull(),
                isNull(),
                same(pageable)
        );
    }

// ---------- 3. EMPTY RESULT ----------

    @Test
    void searchAndFilterActiveAds_whenNoAdsMatch_shouldReturnEmptyPageAndNotQueryUsers() {
        Pageable pageable = PageRequest.of(0, 10);
        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.<Advertisement>empty(pageable));

        Page<AdSearchDTO> result = advertisementService.searchAndFilterActiveAds(
                null, null, null, null, null, pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        verifyNoInteractions(userRepository);
    }

// ---------- 4. OWNER FALLBACK ----------

    @Test
    void searchAndFilterActiveAds_whenOwnerAccountMissing_shouldFallbackToAnonymousName() {
        Pageable pageable = PageRequest.of(0, 10);
        Advertisement ad = makeAd("ad-1", "ghost-owner", AdStatus.ACTIVE);

        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(ad), pageable, 1));
        when(userRepository.findById("ghost-owner")).thenReturn(Optional.empty());

        Page<AdSearchDTO> result = advertisementService.searchAndFilterActiveAds(
                null, null, null, null, null, pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getOwnerUsername()).isEqualTo("ناشناس");
    }

// ---------- 5. PAGE MAPPING + METADATA PRESERVED ----------

    @Test
    void searchAndFilterActiveAds_shouldMapMultipleAdsAndPreservePageMetadata() {
        Pageable pageable = PageRequest.of(1, 2); // page 1, size 2
        Advertisement ad1 = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);
        Advertisement ad2 = makeAd("ad-2", "owner-2", AdStatus.ACTIVE);

        when(advertisementRepository.searchActiveAds(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(ad1, ad2), pageable, 5)); // total 5
        when(userRepository.findById("owner-1")).thenReturn(Optional.of(makeUser("owner-1", "sara", "USER", true)));
        when(userRepository.findById("owner-2")).thenReturn(Optional.of(makeUser("owner-2", "ali", "USER", true)));

        Page<AdSearchDTO> result = advertisementService.searchAndFilterActiveAds(
                null, null, null, null, null, pageable);

        assertThat(result.getTotalElements()).isEqualTo(5);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(2);
        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getContent().get(0).getOwnerUsername()).isEqualTo("sara");
        assertThat(result.getContent().get(1).getOwnerUsername()).isEqualTo("ali");
    }
    // ---------- getAdvertisementsByOwnerId ----------

    @Test
    void getAdvertisementsByOwnerId_shouldReturnMappedPageWithOwnerUsername() {
        Pageable pageable = PageRequest.of(0, 10);
        User owner = makeUser("owner-1", "sara", "USER", true);
        Advertisement ad1 = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);
        Advertisement ad2 = makeAd("ad-2", "owner-1", AdStatus.SOLD);

        when(userRepository.findByID("owner-1")).thenReturn(Optional.of(owner));
        when(advertisementRepository.findByOwnerId("owner-1", pageable))
                .thenReturn(new PageImpl<>(List.of(ad1, ad2), pageable, 2));

        Page<AdSearchDTO> result = advertisementService.getAdvertisementsByOwnerId("owner-1", pageable);

        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getContent().get(0).getOwnerUsername()).isEqualTo("sara");
        assertThat(result.getContent().get(1).getOwnerUsername()).isEqualTo("sara");
        verify(advertisementRepository).findByOwnerId("owner-1", pageable);
    }

    @Test
    void getAdvertisementsByOwnerId_whenUserNotFound_shouldThrowAndNeverTouchAdRepo() {
        when(userRepository.findByID("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.getAdvertisementsByOwnerId("ghost", PageRequest.of(0, 10)))
                .isInstanceOf(NotFoundException.UserNotFoundException.class)
                .hasMessageContaining("کاربر وجود ندارد");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getAdvertisementsByOwnerId_whenUserBanned_shouldThrowAndNeverTouchAdRepo() {
        User banned = makeUser("user-1", "ali", "USER", false);
        when(userRepository.findByID("user-1")).thenReturn(Optional.of(banned));

        assertThatThrownBy(() -> advertisementService.getAdvertisementsByOwnerId("user-1", PageRequest.of(0, 10)))
                .isInstanceOf(ForbiddenException.UserBannedException.class)
                .hasMessageContaining("کاربر مسدود است");

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getAdvertisementsByOwnerId_whenNoAds_shouldReturnEmptyPage() {
        Pageable pageable = PageRequest.of(0, 10);
        User owner = makeUser("owner-1", "sara", "USER", true);

        when(userRepository.findByID("owner-1")).thenReturn(Optional.of(owner));
        when(advertisementRepository.findByOwnerId("owner-1", pageable))
                .thenReturn(Page.<Advertisement>empty(pageable));

        Page<AdSearchDTO> result = advertisementService.getAdvertisementsByOwnerId("owner-1", pageable);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    void getAdvertisementsByOwnerId_whenUsernameIsNull_shouldFallbackToAnonymous() {
        Pageable pageable = PageRequest.of(0, 10);
        User owner = makeUser("owner-1", null, "USER", true); // username is null
        Advertisement ad = makeAd("ad-1", "owner-1", AdStatus.ACTIVE);

        when(userRepository.findByID("owner-1")).thenReturn(Optional.of(owner));
        when(advertisementRepository.findByOwnerId("owner-1", pageable))
                .thenReturn(new PageImpl<>(List.of(ad), pageable, 1));

        Page<AdSearchDTO> result = advertisementService.getAdvertisementsByOwnerId("owner-1", pageable);

        assertThat(result.getContent().get(0).getOwnerUsername()).isEqualTo("ناشناس");
    }

    @Test
    void getAdvertisementsByOwnerId_whenUserIdIsNull_shouldThrowUserNotFound() {
        // Documents current behavior: no pre-validation of userID
        when(userRepository.findByID(null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.getAdvertisementsByOwnerId(null, PageRequest.of(0, 10)))
                .isInstanceOf(NotFoundException.UserNotFoundException.class);

        verifyNoInteractions(advertisementRepository);
    }

    @Test
    void getAdvertisementsByOwnerId_whenUserIdIsBlank_shouldThrowUserNotFound() {
        when(userRepository.findByID("   ")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> advertisementService.getAdvertisementsByOwnerId("   ", PageRequest.of(0, 10)))
                .isInstanceOf(NotFoundException.UserNotFoundException.class);

        verifyNoInteractions(advertisementRepository);
    }

}