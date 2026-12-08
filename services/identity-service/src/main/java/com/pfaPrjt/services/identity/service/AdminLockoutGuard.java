package com.pfaPrjt.services.identity.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.identity.error.ApiException;
import com.pfaPrjt.services.identity.repository.AccountRepository;

import jakarta.persistence.EntityManager;

/**
 * Safeguard from README §8: at least one active account must always keep {@code role:manage}
 * and {@code account:manage}, so administrators cannot lock themselves out.
 *
 * <p>Usage, inside the transaction that changes roles, assignments or account status:
 * <pre>{@code
 * var check = guard.begin();   // serialises administration changes, counts holders
 * ... apply the change ...
 * check.verify();              // rolls back (409) if the change removed the last holder
 * }</pre>
 * The advisory lock prevents two concurrent changes from each removing "the other" last
 * administrator. The rule only forbids going from some holders to none, so it does not block
 * anything before the first administrator has activated their account.
 */
@Component
public class AdminLockoutGuard {

    static final List<String> PROTECTED_PERMISSIONS = List.of("role:manage", "account:manage");
    private static final long ADMINISTRATION_LOCK = 0x1D_E7_17_02L;

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final EntityManager entityManager;

    public AdminLockoutGuard(JdbcTemplate jdbc, AccountRepository accounts, EntityManager entityManager) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Check begin() {
        jdbc.queryForObject("select pg_advisory_xact_lock(?)", Object.class, ADMINISTRATION_LOCK);
        return new Check(countHolders());
    }

    private Map<String, Long> countHolders() {
        entityManager.flush();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String permission : PROTECTED_PERMISSIONS) {
            counts.put(permission, accounts.countActiveHolders(permission));
        }
        return counts;
    }

    public final class Check {

        private final Map<String, Long> before;

        private Check(Map<String, Long> before) {
            this.before = before;
        }

        public void verify() {
            Map<String, Long> after = countHolders();
            for (String permission : PROTECTED_PERMISSIONS) {
                if (before.get(permission) > 0 && after.get(permission) == 0) {
                    throw ApiException.conflict("This change would leave no active account with the '"
                            + permission + "' permission.");
                }
            }
        }
    }
}
