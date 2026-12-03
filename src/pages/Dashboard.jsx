import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  Ticket, Calendar, MapPin, Clock, Download, QrCode,
  ChevronRight, Star, CreditCard, User
} from 'lucide-react';
import { useBooking } from '../context/BookingContext';
import './Dashboard.css';

export default function Dashboard() {
  const { bookings, userInfo } = useBooking();

  const formatPrice = (price) => {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      maximumFractionDigits: 0,
    }).format(price);
  };

  const formatDate = (dateStr) => {
    return new Date(dateStr).toLocaleDateString('en-IN', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
  };

  const totalSpent = bookings.reduce((sum, b) => sum + b.totalAmount, 0);
  const totalTickets = bookings.reduce((sum, b) => sum + b.seats.length, 0);

  return (
    <div className="dashboard">
      <div className="container">
        {/* Header */}
        <motion.div
          className="dashboard__header"
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
        >
          <div className="dashboard__user-info">
            <div className="dashboard__avatar">
              <User size={28} />
            </div>
            <div>
              <h1 className="dashboard__title">
                {userInfo.name ? `Welcome, ${userInfo.name}` : 'My Dashboard'}
              </h1>
              <p className="dashboard__subtitle">
                {userInfo.email || 'Manage your bookings and tickets'}
              </p>
            </div>
          </div>
        </motion.div>

        {/* Stats */}
        <div className="dashboard__stats">
          {[
            { icon: <Ticket size={20} />, label: 'Total Bookings', value: bookings.length, color: 'var(--color-accent-primary)' },
            { icon: <Star size={20} />, label: 'Tickets Purchased', value: totalTickets, color: 'var(--color-accent-secondary)' },
            { icon: <CreditCard size={20} />, label: 'Total Spent', value: formatPrice(totalSpent), color: 'var(--color-accent-tertiary)' },
            { icon: <Calendar size={20} />, label: 'Upcoming Events', value: bookings.length, color: 'var(--color-accent-warning)' },
          ].map((stat, idx) => (
            <motion.div
              key={stat.label}
              className="dashboard__stat-card glass-card"
              initial={{ opacity: 0, y: 20 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ delay: idx * 0.1 }}
            >
              <div className="dashboard__stat-icon" style={{ color: stat.color }}>
                {stat.icon}
              </div>
              <div className="dashboard__stat-value">{stat.value}</div>
              <div className="dashboard__stat-label">{stat.label}</div>
            </motion.div>
          ))}
        </div>

        {/* Bookings */}
        <div className="dashboard__section">
          <h2 className="dashboard__section-title">Your Bookings</h2>

          {bookings.length === 0 ? (
            <motion.div
              className="dashboard__empty glass-card"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
            >
              <Ticket size={48} className="dashboard__empty-icon" />
              <h3>No bookings yet</h3>
              <p>Start by exploring events and booking your first ticket!</p>
              <Link to="/events" className="btn btn-primary">
                Browse Events <ChevronRight size={16} />
              </Link>
            </motion.div>
          ) : (
            <div className="dashboard__bookings">
              {bookings.map((booking, idx) => (
                <motion.div
                  key={booking.id}
                  className="dashboard__booking glass-card"
                  initial={{ opacity: 0, y: 20 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: idx * 0.1 }}
                >
                  <div className="dashboard__booking-header">
                    <div className="dashboard__booking-info">
                      <img
                        src={booking.event.image}
                        alt={booking.event.title}
                        className="dashboard__booking-img"
                      />
                      <div>
                        <h4>{booking.event.title}</h4>
                        <div className="dashboard__booking-meta">
                          <span><MapPin size={12} /> {booking.event.venue}, {booking.event.city}</span>
                          <span><Calendar size={12} /> {formatDate(booking.event.date)}</span>
                          <span><Clock size={12} /> {booking.event.time}</span>
                        </div>
                      </div>
                    </div>
                    <div className="dashboard__booking-status">
                      <span className="badge badge-success">✓ Confirmed</span>
                    </div>
                  </div>

                  <div className="dashboard__booking-body">
                    <div className="dashboard__booking-detail">
                      <span className="dashboard__booking-label">Booking ID</span>
                      <span className="dashboard__booking-value">{booking.id}</span>
                    </div>
                    <div className="dashboard__booking-detail">
                      <span className="dashboard__booking-label">Seats</span>
                      <div className="dashboard__booking-seats">
                        {booking.seats.map(s => (
                          <span key={s.id} className="badge badge-primary">{s.row}{s.number}</span>
                        ))}
                      </div>
                    </div>
                    <div className="dashboard__booking-detail">
                      <span className="dashboard__booking-label">Amount</span>
                      <span className="dashboard__booking-value dashboard__booking-amount">
                        {formatPrice(booking.totalAmount)}
                      </span>
                    </div>
                    <div className="dashboard__booking-detail">
                      <span className="dashboard__booking-label">QR Code</span>
                      <span className="dashboard__booking-value">{booking.qrCode}</span>
                    </div>
                  </div>

                  <div className="dashboard__booking-footer">
                    <button className="btn btn-secondary btn-sm">
                      <QrCode size={14} /> View QR
                    </button>
                    <button className="btn btn-primary btn-sm">
                      <Download size={14} /> Download Ticket
                    </button>
                  </div>
                </motion.div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
