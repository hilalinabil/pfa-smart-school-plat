package com.pfaPrjt.services.request.service;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.request.dto.RequestDtos.RequestTypeForm;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestTypeView;
import com.pfaPrjt.services.request.entity.RequestType;
import com.pfaPrjt.services.request.error.ApiException;
import com.pfaPrjt.services.request.repository.RequestTypeRepository;

/** The catalogue of request types. Types are never deleted (requests refer to them): deactivate. */
@Service
public class RequestTypeService {

    private final RequestTypeRepository types;
    private final Clock clock;

    public RequestTypeService(RequestTypeRepository types, Clock clock) {
        this.types = types;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RequestTypeView> list(boolean includeInactive) {
        return (includeInactive ? types.findAllByOrderBySortOrderAscLabelAsc()
                : types.findByActiveTrueOrderBySortOrderAscLabelAsc()).stream().map(RequestTypeService::view).toList();
    }

    @Transactional
    public RequestTypeView create(String code, RequestTypeForm form) {
        if (types.existsById(code)) {
            throw ApiException.conflict("A request type with this code already exists.");
        }
        RequestType type = new RequestType(code, clock.instant());
        apply(type, form);
        return view(types.save(type));
    }

    @Transactional
    public RequestTypeView update(String code, RequestTypeForm form) {
        RequestType type = types.findById(code).orElseThrow(() -> ApiException.notFound("Request type not found."));
        apply(type, form);
        return view(type);
    }

    private void apply(RequestType type, RequestTypeForm f) {
        type.update(f.label().strip(), f.description() == null ? null : f.description().strip(),
                f.handlingDepartment(), f.requiresAttachment(), f.active(), f.sortOrder(), clock.instant());
    }

    static RequestTypeView view(RequestType t) {
        return new RequestTypeView(t.getCode(), t.getLabel(), t.getDescription(), t.getHandlingDepartment(),
                t.isRequiresAttachment(), t.isActive(), t.getSortOrder());
    }
}
