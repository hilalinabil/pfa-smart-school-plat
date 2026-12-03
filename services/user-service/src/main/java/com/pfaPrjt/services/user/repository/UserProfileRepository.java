package com.pfaPrjt.services.user.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.user.entity.UserProfile;

public interface UserProfileRepository extends JpaRepository<UserProfile, UUID>, JpaSpecificationExecutor<UserProfile> {

    @EntityGraph(attributePaths = {"department", "programme"})
    @Query("select u from UserProfile u where u.id = :id")
    Optional<UserProfile> findDetailedById(UUID id);

    @Query("select count(u) > 0 from UserProfile u where lower(u.email) = lower(:email)")
    boolean existsByEmailIgnoreCase(String email);

    boolean existsByStudentNumber(String studentNumber);

    @Query("select count(u) > 0 from UserProfile u where u.studentNumber = :studentNumber and u.id <> :excludedId")
    boolean existsByStudentNumberExcluding(String studentNumber, UUID excludedId);
}
