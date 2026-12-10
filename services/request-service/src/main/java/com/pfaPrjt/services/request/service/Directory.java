package com.pfaPrjt.services.request.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.pfaPrjt.services.request.dto.RequestDtos.PersonRef;
import com.pfaPrjt.services.request.entity.DirectoryUser;
import com.pfaPrjt.services.request.repository.DirectoryUserRepository;

/** Names of people from the local directory, loaded in one query per response. */
@Component
public class Directory {

    private final DirectoryUserRepository users;

    public Directory(DirectoryUserRepository users) {
        this.users = users;
    }

    public Names names(Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        users.findByUserIdIn(ids.stream().filter(Objects::nonNull).distinct().toList()).stream()
                .filter(DirectoryUser::isKnown)
                .forEach(u -> names.put(u.getUserId(), u.displayName()));
        return new Names(names);
    }

    public record Names(Map<UUID, String> byId) {
        public PersonRef ref(UUID id) {
            return id == null ? null : new PersonRef(id, byId.get(id));
        }
    }
}
