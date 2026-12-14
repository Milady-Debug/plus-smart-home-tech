package ru.yandex.practicum.inventory.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.inventory.dto.InventoryDto;
import ru.yandex.practicum.inventory.dto.ReserveRequest;
import ru.yandex.practicum.inventory.dto.ReserveResponse;
import ru.yandex.practicum.inventory.dto.UpdateInventoryRequest;
import ru.yandex.practicum.inventory.entity.InventoryRecord;
import ru.yandex.practicum.inventory.exception.DuplicateInventoryRecordException;
import ru.yandex.practicum.inventory.exception.InsufficientStockException;
import ru.yandex.practicum.inventory.exception.NotFoundException;
import ru.yandex.practicum.inventory.repository.InventoryRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryService {

    private final InventoryRepository inventoryRepository;

    public List<InventoryDto> findAll() {
        return inventoryRepository.findAll().stream()
                .map(this::toDto)
                .toList();
    }

    public InventoryDto findByProductId(Long productId) {
        return toDto(getByProductId(productId));
    }

    @Transactional
    public InventoryDto create(UpdateInventoryRequest request) {
        if (inventoryRepository.findByProductId(request.productId()).isPresent()) {
            throw new DuplicateInventoryRecordException(
                    "Складская запись для товара с productId=" + request.productId() + " уже существует");
        }
        InventoryRecord record = new InventoryRecord();
        record.setProductId(request.productId());
        record.setQuantity(request.quantity());
        record.setReservedQuantity(0);
        try {
            // saveAndFlush, чтобы нарушение уникальности всплыло здесь, а не при коммите:
            // при гонке двух параллельных POST оба могут пройти проверку isPresent,
            // и без этого перехвата один из них упал бы с 500 вместо 409
            return toDto(inventoryRepository.saveAndFlush(record));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateInventoryRecordException(
                    "Складская запись для товара с productId=" + request.productId() + " уже существует");
        }
    }

    @Transactional
    public InventoryDto updateQuantity(UpdateInventoryRequest request) {
        InventoryRecord record = getByProductId(request.productId());
        record.setQuantity(request.quantity());
        return toDto(inventoryRepository.save(record));
    }

    @Transactional
    public ReserveResponse reserve(ReserveRequest request) {
        InventoryRecord record = getByProductId(request.productId());
        int available = record.getAvailableQuantity();
        if (available < request.quantity()) {
            throw new InsufficientStockException(
                    "Недостаточно товара с productId=" + request.productId()
                            + ": запрошено " + request.quantity() + ", доступно " + available);
        }
        record.setReservedQuantity(record.getReservedQuantity() + request.quantity());
        inventoryRepository.save(record);
        return new ReserveResponse(true, record.getAvailableQuantity(), "Товар зарезервирован");
    }

    @Transactional
    public ReserveResponse release(ReserveRequest request) {
        InventoryRecord record = getByProductId(request.productId());
        if (record.getReservedQuantity() < request.quantity()) {
            throw new IllegalArgumentException(
                    "Нельзя снять резерв больше, чем зарезервировано для товара с productId="
                            + request.productId() + ": запрошено снять " + request.quantity()
                            + ", зарезервировано " + record.getReservedQuantity());
        }
        record.setReservedQuantity(record.getReservedQuantity() - request.quantity());
        inventoryRepository.save(record);
        return new ReserveResponse(true, record.getAvailableQuantity(), "Резерв снят");
    }

    private InventoryRecord getByProductId(Long productId) {
        return inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new NotFoundException(
                        "Складская запись для товара с productId=" + productId + " не найдена"));
    }

    private InventoryDto toDto(InventoryRecord record) {
        return new InventoryDto(
                record.getId(),
                record.getProductId(),
                record.getQuantity(),
                record.getReservedQuantity(),
                record.getAvailableQuantity()
        );
    }
}
