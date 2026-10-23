package com.cabinet.medical.repository;

import com.cabinet.medical.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /** L'email est stocké normalisé (minuscules) : la recherche se fait sur la valeur normalisée. */
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    List<User> findByRoleOrderByLastNameAscFirstNameAsc(User.Role role);

    List<User> findAllByOrderByLastNameAscFirstNameAsc();
}
