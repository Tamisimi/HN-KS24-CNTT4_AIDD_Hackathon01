package com.laundrygo.service;

import com.laundrygo.dto.CreateOrderRequest;
import com.laundrygo.dto.CustomerReportRow;
import com.laundrygo.dto.PickupOrderRequest;
import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.PaymentMethod;
import com.laundrygo.model.RescheduleLog;
import com.laundrygo.model.ServiceCode;
import com.laundrygo.model.ServiceType;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.RescheduleLogRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
  public static final int MIN_WEIGHT_KG = 1;
  public static final int MAX_WEIGHT_KG = 20;
  public static final int PICKUP_GRACE_DAYS = 2;
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MAX_RESCHEDULE_DAYS = 5;
  public static final int FIRST_DAY_HOLDING_FEE = 6000;
  public static final int EXTRA_DAY_HOLDING_FEE = 9000;
  public static final int VND_PER_POINT = 10000;

  private final LaundryOrderRepository orderRepository;
  private final CustomerRepository customerRepository;
  private final ServiceTypeRepository serviceTypeRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final String configuredToday;

  public OrderService(
      LaundryOrderRepository orderRepository,
      CustomerRepository customerRepository,
      ServiceTypeRepository serviceTypeRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${laundrygo.today:2026-12-22}") String configuredToday) {
    this.orderRepository = orderRepository;
    this.customerRepository = customerRepository;
    this.serviceTypeRepository = serviceTypeRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public List<ServiceType> listServiceTypes() {
    return serviceTypeRepository.findAllByOrderByIdAsc();
  }

  public List<Customer> listCustomers() {
    return customerRepository.findAllByOrderByIdAsc();
  }

  public List<LaundryOrder> listOrders(String statusFilter, String serviceTypeFilter, String washDateFilter) {
    OrderStatus targetStatus = parseEnumFilter(statusFilter, OrderStatus.class, "Invalid status filter");
    ServiceCode targetService = parseEnumFilter(serviceTypeFilter, ServiceCode.class, "Invalid serviceType filter");
    LocalDate targetDate = (washDateFilter != null && !washDateFilter.isEmpty())
        ? parseStrictDate(washDateFilter, "washDate")
        : null;

    return orderRepository.findAllByOrderByIdAsc().stream()
        .filter(o -> targetStatus == null || o.getStatus() == targetStatus)
        .filter(o -> targetService == null || o.getServiceType().getCode() == targetService)
        .filter(o -> targetDate == null || o.getWashDate().equals(targetDate))
        .toList();
  }

  private <E extends Enum<E>> E parseEnumFilter(String raw, Class<E> enumType, String errorMessage) {
    if (raw == null || raw.isEmpty()) {
      return null;
    }
    try {
      return Enum.valueOf(enumType, raw);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, errorMessage);
    }
  }

  private LaundryOrder findOrderOrThrow(Long orderId) {
    return orderRepository.findById(orderId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
  }

  /** Holding fee for a positive number of days: 6,000 for day 1 + 9,000 per extra day. */
  public int calculateHoldingFee(int days) {
    if (days <= 0) {
      return 0;
    }
    return FIRST_DAY_HOLDING_FEE + (days - 1) * EXTRA_DAY_HOLDING_FEE;
  }

  public Map<String, Object> getRescheduleHistory(Long orderId) {
    LaundryOrder order = findOrderOrThrow(orderId);
    List<RescheduleLog> history = rescheduleLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", order, "history", history);
  }

  @Transactional
  public Map<String, Object> rescheduleOrder(Long orderId, String rawNewWashDate) {
    LaundryOrder order = findOrderOrThrow(orderId);
    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be rescheduled");
    }
    LocalDate newWashDate = parseStrictDate(rawNewWashDate, "newWashDate");
    LocalDate oldWashDate = order.getWashDate();
    if (!newWashDate.isAfter(oldWashDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newWashDate must be after the current washDate");
    }
    int movedDays = (int) ChronoUnit.DAYS.between(oldWashDate, newWashDate);
    if (movedDays > MAX_RESCHEDULE_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "One reschedule moves the wash date by at most 5 days");
    }
    LocalDate today = getToday();
    if (!oldWashDate.isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "The wash date is today or has passed; it cannot be moved");
    }
    if (order.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum reschedule limit (2) reached");
    }
    if (exceedsCapacity(order.getServiceType(), newWashDate, order.getWeightKg(), order.getId())) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on the new day");
    }

    int fee = calculateHoldingFee(movedDays);
    order.setWashDate(newWashDate);
    order.setRescheduleCount(order.getRescheduleCount() + 1);
    order.setRescheduleFee(order.getRescheduleFee() + fee);
    LaundryOrder saved = orderRepository.save(order);

    RescheduleLog log = new RescheduleLog();
    log.setOrderId(orderId);
    log.setOldWashDate(oldWashDate);
    log.setNewWashDate(newWashDate);
    log.setMovedDays(movedDays);
    log.setFee(fee);
    log.setRescheduledAt(today);
    rescheduleLogRepository.save(log);

    List<RescheduleLog> history = rescheduleLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", saved, "fee", fee, "history", history);
  }

  public LaundryOrder markReady(Long orderId) {
    LaundryOrder order = findOrderOrThrow(orderId);
    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be marked ready");
    }
    LocalDate today = getToday();
    if (order.getWashDate().isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date");
    }
    order.setStatus(OrderStatus.READY);
    order.setPickupDeadline(today.plusDays(PICKUP_GRACE_DAYS));
    return orderRepository.save(order);
  }

  @Transactional
  public LaundryOrder pickupOrder(Long orderId, PickupOrderRequest request) {
    LaundryOrder order = findOrderOrThrow(orderId);
    if (order.getStatus() != OrderStatus.READY) {
      throw new ApiException(HttpStatus.CONFLICT, "Only READY orders can be picked up");
    }
    String rawPayment = request != null ? request.getPaymentMethod() : null;
    PaymentMethod paymentMethod;
    try {
      if (rawPayment == null || rawPayment.isEmpty()) {
        throw new IllegalArgumentException();
      }
      paymentMethod = PaymentMethod.valueOf(rawPayment);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "paymentMethod must be CASH or CARD");
    }

    LocalDate today = getToday();
    boolean isPartialLoss = request != null && Boolean.TRUE.equals(request.getPartialLoss());
    int storageFee;
    int pointsEarned;

    if (isPartialLoss) {
      Integer lostWeightKg = request.getLostWeightKg();
      if (lostWeightKg == null || lostWeightKg < 1 || lostWeightKg >= order.getWeightKg()) {
        throw new ApiException(
            HttpStatus.BAD_REQUEST,
            "lostWeightKg must be a whole number from 1 to less than order weightKg");
      }
      int pricePerKg = order.getServiceType().getPricePerKg();
      order.setPartialLoss(true);
      order.setLostWeightKg(lostWeightKg);
      order.setWashFee((order.getWeightKg() - lostWeightKg) * pricePerKg);
      order.setCompensationFee(lostWeightKg * pricePerKg);
      storageFee = 0;
      pointsEarned = 0;
    } else {
      long rawLateDays = ChronoUnit.DAYS.between(order.getPickupDeadline(), today);
      int lateDays = (int) Math.max(0L, rawLateDays);
      int rawStorageFee = calculateHoldingFee(lateDays);
      storageFee = Math.min(rawStorageFee, order.getWashFee());
      pointsEarned = (lateDays == 0) ? (order.getWashFee() / VND_PER_POINT) : 0;
      if (pointsEarned > 0) {
        Customer customer = order.getCustomer();
        customer.setPoints(customer.getPoints() + pointsEarned);
        customerRepository.save(customer);
      }
    }

    order.setStorageFee(storageFee);
    order.setPointsEarned(pointsEarned);
    order.setPaymentMethod(paymentMethod);
    order.setStatus(OrderStatus.PICKED_UP);
    order.setPickedUpDate(today);
    return orderRepository.save(order);
  }

  public List<CustomerReportRow> getCustomerReport(String fromRaw, String toRaw) {
    LocalDate fromDate = parseStrictDate(fromRaw, "from");
    LocalDate toDate = parseStrictDate(toRaw, "to");
    if (fromDate.isAfter(toDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "from date cannot be after to date");
    }

    Map<Long, CustomerReportAccumulator> grouped = new TreeMap<>();
    for (LaundryOrder order : orderRepository.findAllByOrderByIdAsc()) {
      if (order.getStatus() != OrderStatus.PICKED_UP || order.getPickedUpDate() == null) {
        continue;
      }
      LocalDate pickedUp = order.getPickedUpDate();
      if (pickedUp.isBefore(fromDate) || pickedUp.isAfter(toDate)) {
        continue;
      }
      Customer customer = order.getCustomer();
      CustomerReportAccumulator acc = grouped.computeIfAbsent(
          customer.getId(),
          id -> new CustomerReportAccumulator(id, customer.getName()));
      acc.pickedUpCount += 1;
      if (order.getPickupDeadline() != null && pickedUp.isAfter(order.getPickupDeadline())) {
        acc.lateCount += 1;
      }
      acc.totalAmount += order.getWashFee() + order.getRescheduleFee() + order.getStorageFee();
    }

    return grouped.values().stream()
        .map(acc -> new CustomerReportRow(acc.customerId, acc.customerName, acc.pickedUpCount, acc.lateCount, acc.totalAmount))
        .toList();
  }

  private static class CustomerReportAccumulator {
    final Long customerId;
    final String customerName;
    int pickedUpCount = 0;
    int lateCount = 0;
    int totalAmount = 0;

    CustomerReportAccumulator(Long customerId, String customerName) {
      this.customerId = customerId;
      this.customerName = customerName;
    }
  }

  /** Kilograms already booked for one service type on one wash day. CANCELLED orders do not use machines. */
  private int bookedKg(Long serviceTypeId, LocalDate washDate, Long ignoredOrderId) {
    return orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(serviceTypeId, washDate, OrderStatus.CANCELLED)
        .stream()
        .filter(other -> !other.getId().equals(ignoredOrderId))
        .mapToInt(LaundryOrder::getWeightKg)
        .sum();
  }

  private boolean exceedsCapacity(ServiceType serviceType, LocalDate washDate, int weightKg, Long ignoredOrderId) {
    return bookedKg(serviceType.getId(), washDate, ignoredOrderId) + weightKg > serviceType.getDailyCapacityKg();
  }

  public LaundryOrder createOrder(CreateOrderRequest request) {
    if (request == null || request.getCustomerId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "customerId is required");
    }
    ServiceCode code;
    try {
      code = ServiceCode.valueOf(String.valueOf(request.getServiceType()));
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "serviceType must be WASH_FOLD, DRY_CLEAN or BEDDING");
    }
    Integer weightKg = request.getWeightKg();
    if (weightKg == null || weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "weightKg must be a whole number from 1 to 20");
    }
    LocalDate washDate = parseStrictDate(request.getWashDate(), "washDate");
    if (washDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "washDate cannot be in the past");
    }
    Customer customer = customerRepository.findById(request.getCustomerId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Customer not found"));
    ServiceType serviceType = serviceTypeRepository.findByCode(code)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Service type not found"));
    if (exceedsCapacity(serviceType, washDate, weightKg, -1L)) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on that day");
    }

    LaundryOrder order = new LaundryOrder();
    order.setCustomer(customer);
    order.setServiceType(serviceType);
    order.setWeightKg(weightKg);
    order.setWashDate(washDate);
    order.setWashFee(weightKg * serviceType.getPricePerKg());
    order.setStatus(OrderStatus.RECEIVED);
    return orderRepository.save(order);
  }
}
