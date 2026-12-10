package com.pfaPrjt.services.request.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.request.entity.DirectoryUser;

public interface DirectoryUserRepository extends JpaRepository<DirectoryUser, UUID> {

    List<DirectoryUser> findByUserIdIn(Collection<UUID> ids);

    /** Active staff and teachers who can be given a request, optionally of some departments. */
    @Query("""
            select u from DirectoryUser u
            where u.userType <> 'STUDENT' and u.accountStatus = 'ACTIVE' and u.email is not null
              and (:allDepartments = true or u.departmentCode in :departments)
            order by u.lastName, u.firstName
            """)
    List<DirectoryUser> findAssignableStaff(boolean allDepartments, Collection<String> departments);
}
