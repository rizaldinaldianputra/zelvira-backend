package com.zelvira.zelvira.service;

import com.zelvira.zelvira.dto.OrganizationRequest;
import com.zelvira.zelvira.entity.Merchant;
import com.zelvira.zelvira.entity.Organization;
import com.zelvira.zelvira.repository.MerchantRepository;
import com.zelvira.zelvira.repository.OrganizationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final MerchantRepository merchantRepository;

    public OrganizationService(OrganizationRepository organizationRepository,
            MerchantRepository merchantRepository) {
        this.organizationRepository = organizationRepository;
        this.merchantRepository = merchantRepository;
    }

    public Organization getOrganization() {
        return organizationRepository.findFirstByOrderByIdAsc()
                .orElse(Organization.builder()
                        .name("Zelvira")
                        .address("Jl. Contoh No. 123")
                        .email("info@zelvira.com")
                        .build());
    }

    @Transactional
    public Organization updateOrganization(OrganizationRequest request) {
        Organization organization = organizationRepository.findFirstByOrderByIdAsc()
                .orElse(new Organization());

        organization.setName(request.getName());
        organization.setAddress(request.getAddress());
        organization.setPhoneNumber(request.getPhoneNumber());
        organization.setEmail(request.getEmail());
        organization.setInstagramUrl(request.getInstagramUrl());
        organization.setFacebookUrl(request.getFacebookUrl());
        organization.setTwitterUrl(request.getTwitterUrl());
        organization.setYoutubeUrl(request.getYoutubeUrl());
        organization.setTiktokUrl(request.getTiktokUrl());
        organization.setLinkedinUrl(request.getLinkedinUrl());
        organization.setPlaystoreUrl(request.getPlaystoreUrl());
        organization.setAppstoreUrl(request.getAppstoreUrl());
        organization.setLatitude(request.getLatitude());
        organization.setLongitude(request.getLongitude());
        organization.setOriginProvinceId(request.getOriginProvinceId());
        organization.setOriginCityId(request.getOriginCityId());
        organization.setOriginDistrictId(request.getOriginDistrictId());
        organization.setOriginSubdistrictId(request.getOriginSubdistrictId());
        organization.setOriginLocationName(request.getOriginLocationName());
        organization.setLogoUrl(request.getLogoUrl());
        organization.setBannerUrl(request.getBannerUrl());

        Organization saved = organizationRepository.save(organization);
        syncOfficialMerchant(saved);
        return saved;
    }

    private void syncOfficialMerchant(Organization org) {
        merchantRepository.findById(MerchantContextService.OFFICIAL_MERCHANT_ID).ifPresent(m -> {
            if (org.getName() != null && !org.getName().isBlank()) {
                m.setName(org.getName());
            }
            if (org.getAddress() != null) {
                m.setAddressLine(org.getAddress());
            }
            if (org.getPhoneNumber() != null) {
                m.setPicPhone(org.getPhoneNumber());
            }
            if (org.getLogoUrl() != null && !org.getLogoUrl().isBlank()) {
                m.setLogoUrl(org.getLogoUrl());
            }
            if (org.getBannerUrl() != null && !org.getBannerUrl().isBlank()) {
                m.setBannerUrl(org.getBannerUrl());
            }
            if (org.getLatitude() != null) {
                m.setLatitude(org.getLatitude());
            }
            if (org.getLongitude() != null) {
                m.setLongitude(org.getLongitude());
            }
            m.setProvinceId(parseLongSafe(org.getOriginProvinceId()));
            m.setCityId(parseLongSafe(org.getOriginCityId()));
            m.setDistrictId(parseLongSafe(org.getOriginDistrictId()));
            if (org.getOriginLocationName() != null && !org.getOriginLocationName().isBlank()) {
                m.setCityName(org.getOriginLocationName());
            }
            if (m.getStatus() != Merchant.Status.ACTIVE) {
                m.setStatus(Merchant.Status.ACTIVE);
            }
            merchantRepository.save(m);
        });
    }

    private Long parseLongSafe(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
