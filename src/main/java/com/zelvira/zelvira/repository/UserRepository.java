package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByPhoneNumber(String phoneNumber);

    Boolean existsByEmail(String email);

    boolean existsByEmailIgnoreCase(String email);

    long countBySystemRoleId(Long systemRoleId);
}
