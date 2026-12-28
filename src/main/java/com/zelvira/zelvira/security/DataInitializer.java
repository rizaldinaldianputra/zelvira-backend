package com.zelvira.zelvira.security;

import com.zelvira.zelvira.entity.Merchant;
import com.zelvira.zelvira.entity.MerchantMember;
import com.zelvira.zelvira.entity.MerchantWallet;
import com.zelvira.zelvira.entity.Role;
import com.zelvira.zelvira.entity.SeoConfig;
import com.zelvira.zelvira.entity.User;
import com.zelvira.zelvira.repository.LocationRepository;
import com.zelvira.zelvira.repository.MerchantMemberRepository;
import com.zelvira.zelvira.repository.MerchantRepository;
import com.zelvira.zelvira.repository.MerchantWalletRepository;
import com.zelvira.zelvira.repository.RoleRepository;
import com.zelvira.zelvira.repository.SeoConfigRepository;
import com.zelvira.zelvira.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

@Component
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final SeoConfigRepository seoConfigRepository;
    private final LocationRepository locationRepository;
    private final MerchantRepository merchantRepository;
    private final MerchantMemberRepository merchantMemberRepository;
    private final MerchantWalletRepository merchantWalletRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final DataSource dataSource;

    public DataInitializer(UserRepository userRepository,
            RoleRepository roleRepository,
            SeoConfigRepository seoConfigRepository,
            LocationRepository locationRepository,
            MerchantRepository merchantRepository,
            MerchantMemberRepository merchantMemberRepository,
            MerchantWalletRepository merchantWalletRepository,
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            DataSource dataSource) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.seoConfigRepository = seoConfigRepository;
        this.locationRepository = locationRepository;
        this.merchantRepository = merchantRepository;
        this.merchantMemberRepository = merchantMemberRepository;
        this.merchantWalletRepository = merchantWalletRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.dataSource = dataSource;
    }

    /** Password used only when the admin account is first created. */
    @Value("${app.admin.initial-password:password}")
    private String adminInitialPassword;

    @Override
    public void run(String... args) {
        log.info("Initializing security and master data...");

        // 1. Initialize Roles
        Role adminRole = createRoleIfNotFound("ROLE_ADMIN");
        Role userRole = createRoleIfNotFound("ROLE_USER");
        createRoleIfNotFound("ROLE_MERCHANT");
        createRoleIfNotFound("ROLE_CUSTOMER_SERVICE");
        createRoleIfNotFound("ROLE_SHIPPING");

        // 2. Initialize Admin User (only set password on first creation, never overwrite existing password)
        userRepository.findByEmail("admin@zelvira.com").ifPresentOrElse(
                admin -> {
                    if (!Boolean.TRUE.equals(admin.getIsActive())) {
                        admin.setIsActive(true);
                        userRepository.save(admin);
                    }
                    log.info("Admin user already exists, leaving its password untouched: admin@zelvira.com");
                },
                () -> {
                    User admin = User.builder()
                            .email("admin@zelvira.com")
                            .password(passwordEncoder.encode(adminInitialPassword))
                            .fullName("System Administrator")
                            .isActive(true)
                            .roles(Set.of(adminRole, userRole))
                            .build();
                    userRepository.save(admin);
                    log.info("Created default admin user: admin@zelvira.com");
                });

        // 3. Initialize Global SEO
        if (seoConfigRepository.findByPageName("GLOBAL").isEmpty()) {
            SeoConfig globalSeo = SeoConfig.builder()
                    .pageName("GLOBAL")
                    .scriptCode("<!-- Global SEO Script -->")
                    .build();
            seoConfigRepository.save(globalSeo);
            log.info("Created default GLOBAL SEO configuration");
        }

        // 4. Seed Locations if empty
        seedLocationsIfEmpty();

        // 5. Seed Official Merchant (id = 1, Zelvira Admin) & backfill null merchant_id
        seedOfficialMerchant();
    }

    private void seedOfficialMerchant() {
        try {
            User admin = userRepository.findByEmail("admin@zelvira.com").orElse(null);
            if (admin == null) return;

            Merchant official = merchantRepository.findByCode("ZELVIRA-OFFICIAL")
                    .or(() -> merchantRepository.findById(1L))
                    .orElseGet(() -> {
                        Merchant m = merchantRepository.save(Merchant.builder()
                                .name("Zelvira Official")
                                .slug("zelvira-official")
                                .code("ZELVIRA-OFFICIAL")
                                .description("Official Store - Zelvira Admin")
                                .status(Merchant.Status.ACTIVE)
                                .ownerUserId(admin.getId())
                                .commissionRate(BigDecimal.ZERO)
                                .build());
                        log.info("Created official merchant: {} (id={})", m.getName(), m.getId());
                        return m;
                    });

            if (!merchantMemberRepository.existsByMerchantIdAndUserIdAndIsActiveTrue(official.getId(), admin.getId())) {
                merchantMemberRepository.save(MerchantMember.builder()
                        .merchantId(official.getId())
                        .userId(admin.getId())
                        .role(MerchantMember.Role.OWNER)
                        .isActive(true)
                        .invitedBy(admin.getId())
                        .build());
            }

            if (merchantWalletRepository.findByMerchantId(official.getId()).isEmpty()) {
                merchantWalletRepository.save(MerchantWallet.builder()
                        .merchantId(official.getId())
                        .build());
            }

            Long officialId = official.getId();
            String[] tables = {"products", "orders", "cart_items", "stock_transaction", "vouchers", "flash_sales", "social_accounts", "social_posts", "purchase_orders", "goods_receipts", "suppliers", "chat_rooms"};
            for (String table : tables) {
                try {
                    jdbcTemplate.update("UPDATE " + table + " SET merchant_id = ? WHERE merchant_id IS NULL", officialId);
                } catch (Exception ignored) {
                    // Table may not exist yet or have a different physical name
                }
            }
        } catch (Exception e) {
            log.warn("Could not seed official merchant: {}", e.getMessage());
        }
    }

    private Role createRoleIfNotFound(String name) {
        Optional<Role> role = roleRepository.findByName(name);
        if (role.isEmpty()) {
            Role newRole = Role.builder().name(name).build();
            log.info("Creating role: {}", name);
            return roleRepository.save(newRole);
        }
        return role.get();
    }

    private void seedLocationsIfEmpty() {
        try {
            long count = locationRepository.count();
            if (count == 0) {
                ClassPathResource resource = new ClassPathResource("cmn_location.sql");
                if (resource.exists()) {
                    log.info("Locations table is empty. Seeding locations from cmn_location.sql...");
                    ResourceDatabasePopulator populator = new ResourceDatabasePopulator(resource);
                    populator.setContinueOnError(true);
                    populator.execute(dataSource);
                    log.info("Locations seeding completed! Total locations loaded: {}", locationRepository.count());
                }
            }
        } catch (Exception e) {
            log.error("Failed to seed locations: {}", e.getMessage());
        }
    }
}
