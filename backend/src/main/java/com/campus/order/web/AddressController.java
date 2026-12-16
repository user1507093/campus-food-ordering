package com.campus.order.web;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Address;
import com.campus.order.entity.User;
import com.campus.order.repository.AddressRepository;
import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 地址簿：增删改查、默认地址
 */
@RestController
@RequestMapping("/api/addresses")
public class AddressController {

    private final AddressRepository addressRepository;
    private final AuthService authService;

    public AddressController(AddressRepository addressRepository, AuthService authService) {
        this.addressRepository = addressRepository;
        this.authService = authService;
    }

    public record AddressRequest(String contactName, String phone, String detail, Boolean isDefault) {
    }

    @GetMapping
    public List<Address> list(HttpServletRequest request) {
        User user = authService.requireUser(request);
        return addressRepository.findByUserIdOrderByIsDefaultDescIdDesc(user.getId());
    }

    @PostMapping
    @Transactional
    public Address create(HttpServletRequest request, @RequestBody AddressRequest body) {
        User user = authService.requireUser(request);
        String detail = body.detail() == null ? "" : body.detail().trim();
        String contactName = body.contactName() == null ? "" : body.contactName().trim();
        if (detail.isEmpty()) {
            throw new ApiException(400, "地址不能为空");
        }
        if (contactName.isEmpty()) {
            throw new ApiException(400, "联系人不能为空");
        }

        boolean first = addressRepository.countByUserId(user.getId()) == 0;
        boolean makeDefault = Boolean.TRUE.equals(body.isDefault()) || first;
        if (makeDefault) {
            clearDefaults(user.getId());
        }

        Address address = new Address();
        address.setUserId(user.getId());
        address.setContactName(contactName);
        address.setPhone(body.phone() == null ? null : body.phone().trim());
        address.setDetail(detail);
        address.setIsDefault(makeDefault);
        return addressRepository.save(address);
    }

    @PutMapping("/{id}")
    @Transactional
    public Address update(HttpServletRequest request, @PathVariable Long id, @RequestBody AddressRequest body) {
        User user = authService.requireUser(request);
        Address address = addressRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ApiException(404, "地址不存在"));

        if (body.contactName() != null) {
            String contactName = body.contactName().trim();
            if (contactName.isEmpty()) {
                throw new ApiException(400, "联系人不能为空");
            }
            address.setContactName(contactName);
        }
        if (body.phone() != null) {
            address.setPhone(body.phone().trim());
        }
        if (body.detail() != null) {
            String detail = body.detail().trim();
            if (detail.isEmpty()) {
                throw new ApiException(400, "地址不能为空");
            }
            address.setDetail(detail);
        }
        if (Boolean.TRUE.equals(body.isDefault())) {
            clearDefaults(user.getId());
            address.setIsDefault(true);
        } else if (Boolean.FALSE.equals(body.isDefault())) {
            address.setIsDefault(false);
        }
        return addressRepository.save(address);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public java.util.Map<String, Object> delete(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        Address address = addressRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ApiException(404, "地址不存在"));
        boolean wasDefault = Boolean.TRUE.equals(address.getIsDefault());
        addressRepository.delete(address);
        if (wasDefault) {
            List<Address> remaining = addressRepository.findByUserIdOrderByIsDefaultDescIdDesc(user.getId());
            if (!remaining.isEmpty()) {
                Address next = remaining.get(0);
                next.setIsDefault(true);
                addressRepository.save(next);
            }
        }
        return java.util.Map.of("deleted", true);
    }

    @PostMapping("/{id}/default")
    @Transactional
    public Address setDefault(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        Address address = addressRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ApiException(404, "地址不存在"));
        clearDefaults(user.getId());
        address.setIsDefault(true);
        return addressRepository.save(address);
    }

    private void clearDefaults(Long userId) {
        List<Address> addresses = addressRepository.findByUserIdOrderByIsDefaultDescIdDesc(userId);
        for (Address item : addresses) {
            if (Boolean.TRUE.equals(item.getIsDefault())) {
                item.setIsDefault(false);
            }
        }
        addressRepository.saveAll(addresses);
    }
}
