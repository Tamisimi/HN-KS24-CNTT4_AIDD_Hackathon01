import { useEffect, useState } from "react";
import {
  createOrder,
  fetchCustomerReport,
  fetchCustomers,
  fetchHealth,
  fetchOrders,
  fetchRescheduleHistory,
  fetchServiceTypes,
  markOrderReady,
  pickupOrder,
  rescheduleOrder,
} from "./api/ordersApi";

const INITIAL_FORM = {
  customerId: "1",
  serviceType: "WASH_FOLD",
  weightKg: "3",
  washDate: "2026-12-28",
};

const STATUS_LABELS = {
  RECEIVED: "Đã nhận đồ",
  READY: "Giặt xong",
  PICKED_UP: "Khách đã lấy",
  CANCELLED: "Đã huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [serviceTypes, setServiceTypes] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", serviceType: "", washDate: "" });
  const [banner, setBanner] = useState(null);
  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [newWashDate, setNewWashDate] = useState("");
  const [historyModal, setHistoryModal] = useState(null);
  const [pickupTarget, setPickupTarget] = useState(null);
  const [pickupForm, setPickupForm] = useState({ paymentMethod: "CASH", partialLoss: false, lostWeightKg: "1" });
  const [reportRange, setReportRange] = useState({ from: "2026-12-10", to: "2026-12-21" });
  const [reportRows, setReportRows] = useState([]);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData] = await Promise.all([fetchHealth(), fetchOrders(nextFilters)]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
    Promise.all([fetchServiceTypes(), fetchCustomers()])
      .then(([serviceData, customerData]) => {
        setServiceTypes(serviceData.serviceTypes);
        setCustomers(customerData.customers);
      })
      .catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const payload = { ...form, customerId: Number(form.customerId), weightKg: Number(form.weightKg) };
      const data = await createOrder(payload);
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  async function handleMarkReady(orderId) {
    try {
      await markOrderReady(orderId);
      setBanner({ type: "ok", text: `Đơn #${orderId} đã giặt xong` });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openReschedule(order) {
    setRescheduleTarget(order);
    setNewWashDate(order.washDate);
  }

  async function handleRescheduleSubmit(event) {
    event.preventDefault();
    if (!rescheduleTarget) return;
    try {
      const data = await rescheduleOrder(rescheduleTarget.id, newWashDate);
      setBanner({ type: "ok", text: `Đã dời đơn #${rescheduleTarget.id} sang ${data.order.washDate} (phí ${money(data.fee)})` });
      setRescheduleTarget(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(orderId) {
    try {
      const data = await fetchRescheduleHistory(orderId);
      setHistoryModal({ order: data.order, history: data.history });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openPickup(order) {
    setPickupTarget(order);
    setPickupForm({ paymentMethod: "CASH", partialLoss: false, lostWeightKg: "1" });
  }

  async function handlePickupSubmit(event) {
    event.preventDefault();
    if (!pickupTarget) return;
    try {
      const payload = {
        paymentMethod: pickupForm.paymentMethod,
        partialLoss: pickupForm.partialLoss,
        ...(pickupForm.partialLoss ? { lostWeightKg: Number(pickupForm.lostWeightKg) } : {}),
      };
      const data = await pickupOrder(pickupTarget.id, payload);
      const updated = data.order;
      setBanner({
        type: "ok",
        text: `Đơn #${updated.id} đã lấy (${updated.paymentMethod}) · Lưu kho: ${money(updated.storageFee)} · Điểm: +${updated.pointsEarned}`,
      });
      setPickupTarget(null);
      const customerData = await fetchCustomers();
      setCustomers(customerData.customers);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleLoadReport(event) {
    event.preventDefault();
    try {
      const data = await fetchCustomerReport(reportRange.from, reportRange.to);
      setReportRows(data.customers);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>LaundryGo</h1>
      <div className="meta">Quản lý đơn giặt là · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn giặt</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })}>
            {customers.map((customer) => (
              <option key={customer.id} value={customer.id}>{customer.name} ({customer.points} điểm)</option>
            ))}
          </select>
          <select value={form.serviceType} onChange={(e) => setForm({ ...form, serviceType: e.target.value })}>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>
                {service.name} ({money(service.pricePerKg)}/kg)
              </option>
            ))}
          </select>
          <label>
            Số kg <input type="number" min="1" max="20" value={form.weightKg} onChange={(e) => setForm({ ...form, weightKg: e.target.value })} />
          </label>
          <label>
            Ngày giặt <input type="date" value={form.washDate} onChange={(e) => setForm({ ...form, washDate: e.target.value })} />
          </label>
          <span />
          <button type="submit">Tạo đơn</button>
        </form>
      </div>

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <select value={filters.serviceType} onChange={(e) => changeFilter("serviceType", e.target.value)}>
            <option value="">Tất cả dịch vụ</option>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>{service.name}</option>
            ))}
          </select>
          <label>
            Ngày giặt <input type="date" value={filters.washDate} onChange={(e) => changeFilter("washDate", e.target.value)} />
          </label>
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Khách</th><th>Dịch vụ</th><th>Số kg</th><th>Ngày giặt</th><th>Tiền giặt</th><th>Hạn lấy</th><th>Trạng thái</th><th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {orders.map((order) => (
              <tr key={order.id}>
                <td>{order.id}</td>
                <td>{order.customer?.name}</td>
                <td>{order.serviceType?.name}</td>
                <td>{order.weightKg}</td>
                <td>{order.washDate}</td>
                <td>{money(order.washFee)}</td>
                <td>{order.pickupDeadline || ""}</td>
                <td>{STATUS_LABELS[order.status] || order.status}</td>
                <td>
                  {order.status === "RECEIVED" && (
                    <>
                      <button type="button" onClick={() => handleMarkReady(order.id)}>Giặt xong</button>{" "}
                      <button type="button" className="secondary" onClick={() => openReschedule(order)}>Dời lịch</button>{" "}
                    </>
                  )}
                  {order.status === "READY" && (
                    <>
                      <button type="button" onClick={() => openPickup(order)}>Lấy đồ</button>{" "}
                    </>
                  )}
                  <button type="button" className="secondary" onClick={() => handleViewHistory(order.id)}>
                    Lịch sử ({order.rescheduleCount || 0})
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {rescheduleTarget && (
        <div className="card">
          <h3>Dời lịch đơn #{rescheduleTarget.id} (Ngày giặt hiện tại: {rescheduleTarget.washDate})</h3>
          <form className="filter-row" onSubmit={handleRescheduleSubmit}>
            <label>
              Ngày giặt mới <input type="date" value={newWashDate} onChange={(e) => setNewWashDate(e.target.value)} required />
            </label>
            <button type="submit">Xác nhận dời</button>
            <button type="button" className="secondary" onClick={() => setRescheduleTarget(null)}>Đóng</button>
          </form>
        </div>
      )}

      {historyModal && (
        <div className="card">
          <div className="filter-row" style={{ justifyContent: "space-between", alignItems: "center" }}>
            <h3 style={{ margin: 0 }}>Lịch sử dời lịch đơn #{historyModal.order.id} (Tổng phí: {money(historyModal.order.rescheduleFee)})</h3>
            <button type="button" className="secondary" onClick={() => setHistoryModal(null)}>Đóng</button>
          </div>
          {historyModal.history.length === 0 ? (
            <p>Đơn chưa có lịch sử dời lịch được ghi nhận.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th><th>Ngày cũ</th><th>Ngày mới</th><th>Số ngày dời</th><th>Phí</th><th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {historyModal.history.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.oldWashDate}</td>
                    <td>{item.newWashDate}</td>
                    <td>{item.movedDays}</td>
                    <td>{money(item.fee)}</td>
                    <td>{item.rescheduledAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      {pickupTarget && (
        <div className="card">
          <h3>Lấy đồ đơn #{pickupTarget.id} ({pickupTarget.customer?.name} · {pickupTarget.weightKg} kg)</h3>
          <form className="filter-row" style={{ flexWrap: "wrap", alignItems: "center" }} onSubmit={handlePickupSubmit}>
            <label>
              Thanh toán{" "}
              <select
                value={pickupForm.paymentMethod}
                onChange={(e) => setPickupForm({ ...pickupForm, paymentMethod: e.target.value })}
              >
                <option value="CASH">Tiền mặt (CASH)</option>
                <option value="CARD">Thẻ (CARD)</option>
              </select>
            </label>
            <label>
              <input
                type="checkbox"
                checked={pickupForm.partialLoss}
                onChange={(e) => setPickupForm({ ...pickupForm, partialLoss: e.target.checked })}
              />{" "}
              Thất lạc một phần
            </label>
            {pickupForm.partialLoss && (
              <label>
                Số kg thất lạc{" "}
                <input
                  type="number"
                  min="1"
                  max={Math.max(1, pickupTarget.weightKg - 1)}
                  value={pickupForm.lostWeightKg}
                  onChange={(e) => setPickupForm({ ...pickupForm, lostWeightKg: e.target.value })}
                  required
                />
              </label>
            )}
            <button type="submit">Xác nhận lấy đồ</button>
            <button type="button" className="secondary" onClick={() => setPickupTarget(null)}>Đóng</button>
          </form>
        </div>
      )}

      <div className="card">
        <h3>Báo cáo theo khách (theo ngày lấy đồ)</h3>
        <form className="filter-row" onSubmit={handleLoadReport}>
          <label>
            Từ ngày <input type="date" value={reportRange.from} onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })} />
          </label>
          <label>
            Đến ngày <input type="date" value={reportRange.to} onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })} />
          </label>
          <button type="submit">Xem báo cáo</button>
        </form>
        <table>
          <thead>
            <tr>
              <th>Mã khách</th><th>Tên khách</th><th>Số đơn đã lấy</th><th>Số đơn lấy trễ</th><th>Tổng tiền</th>
            </tr>
          </thead>
          <tbody>
            {reportRows.length === 0 ? (
              <tr><td colSpan="5">Chưa có dữ liệu báo cáo (chọn khoảng ngày và bấm Xem báo cáo).</td></tr>
            ) : (
              reportRows.map((row) => (
                <tr key={row.customerId}>
                  <td>{row.customerId}</td>
                  <td>{row.customerName}</td>
                  <td>{row.pickedUpCount}</td>
                  <td>{row.lateCount}</td>
                  <td>{money(row.totalAmount)}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
