import { useParams, useNavigate, Link } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import {
  ArrowLeft, MapPin, Calendar, Clock, Star, Users, Share2,
  Heart, ChevronRight, CreditCard, Smartphone, CheckCircle,
  Loader, Ticket, Download, QrCode
} from 'lucide-react';
import { useBooking } from '../context/BookingContext';
import SeatMap from '../components/SeatMap';
import { events } from '../data/events';
import './EventDetail.css';

export default function EventDetail() {
  const { id } = useParams();
  const navigate = useNavigate();
  const {
    selectedSeats, bookingStep, setStep,
    userInfo, updateUserInfo,
    paymentInfo, updatePaymentInfo,
    processBooking, isProcessing,
    bookingId, resetBooking, selectEvent
  } = useBooking();

  const event = events.find(e => e.id === id);

  if (!event) {
    return (
      <div className="event-detail__not-found">
        <h2>Event not found</h2>
        <Link to="/events" className="btn btn-primary">Browse Events</Link>
      </div>
    );
  }

  const totalAmount = selectedSeats.reduce((sum, s) => sum + s.price, 0);
  const formatPrice = (price) => {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      maximumFractionDigits: 0,
    }).format(price);
  };

  const formatDate = (dateStr) => {
    return new Date(dateStr).toLocaleDateString('en-IN', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
  };

  const handleProceedToReview = () => {
    if (selectedSeats.length > 0) {
      selectEvent(event);
      setStep(2);
    }
  };

  const handleProceedToPayment = () => {
    if (userInfo.name && userInfo.email && userInfo.phone) {
      setStep(3);
    }
  };

  const handleConfirmPayment = async () => {
    await processBooking();
  };

  const handleNewBooking = () => {
    resetBooking();
    navigate('/events');
  };

  return (
    <div className="event-detail">
      {/* Hero Banner */}
      <section className="event-detail__hero">
        <img src={event.banner} alt={event.title} className="event-detail__hero-img" />
        <div className="event-detail__hero-overlay" />
        <div className="container event-detail__hero-content">
          <button onClick={() => navigate(-1)} className="event-detail__back btn btn-secondary btn-sm">
            <ArrowLeft size={16} /> Back
          </button>
          <div className="event-detail__hero-info">
            <span className="badge badge-primary">{event.category}</span>
            <h1 className="event-detail__hero-title">{event.title}</h1>
            <p className="event-detail__hero-artist">{event.artist}</p>
          </div>
        </div>
      </section>

      <div className="container">
        {/* Progress Steps */}
        <div className="event-detail__steps">
          {['Select Seats', 'Your Details', 'Payment', 'Confirmed'].map((label, idx) => (
            <div
              key={label}
              className={`event-detail__step ${bookingStep >= idx + 1 ? 'event-detail__step--active' : ''} ${bookingStep === idx + 1 || (idx === 0 && bookingStep < 2) ? 'event-detail__step--current' : ''}`}
            >
              <div className="event-detail__step-number">
                {bookingStep > idx + 1 ? <CheckCircle size={16} /> : idx + 1}
              </div>
              <span>{label}</span>
            </div>
          ))}
        </div>

        <div className="event-detail__layout">
          {/* Main Content */}
          <div className="event-detail__main">
            <AnimatePresence mode="wait">
              {/* STEP 1: Seat Selection */}
              {(bookingStep === 0 || bookingStep === 1) && (
                <motion.div
                  key="seats"
                  initial={{ opacity: 0, x: -20 }}
                  animate={{ opacity: 1, x: 0 }}
                  exit={{ opacity: 0, x: 20 }}
                >
                  {/* Event Info */}
                  <div className="event-detail__info glass-card">
                    <div className="event-detail__info-grid">
                      <div className="event-detail__info-item">
                        <MapPin size={16} />
                        <div>
                          <span className="event-detail__info-label">Venue</span>
                          <span className="event-detail__info-value">{event.venue}, {event.city}</span>
                        </div>
                      </div>
                      <div className="event-detail__info-item">
                        <Calendar size={16} />
                        <div>
                          <span className="event-detail__info-label">Date</span>
                          <span className="event-detail__info-value">{formatDate(event.date)}</span>
                        </div>
                      </div>
                      <div className="event-detail__info-item">
                        <Clock size={16} />
                        <div>
                          <span className="event-detail__info-label">Time</span>
                          <span className="event-detail__info-value">{event.time} · {event.duration}</span>
                        </div>
                      </div>
                      <div className="event-detail__info-item">
                        <Users size={16} />
                        <div>
                          <span className="event-detail__info-label">Available</span>
                          <span className="event-detail__info-value">{event.availableSeats.toLocaleString()} seats</span>
                        </div>
                      </div>
                    </div>
                    <p className="event-detail__desc">{event.description}</p>
                    <div className="event-detail__actions-row">
                      <button className="btn btn-secondary btn-sm"><Heart size={14} /> Wishlist</button>
                      <button className="btn btn-secondary btn-sm"><Share2 size={14} /> Share</button>
                    </div>
                  </div>

                  {/* Seat Map */}
                  <SeatMap event={event} />
                </motion.div>
              )}

              {/* STEP 2: User Details */}
              {bookingStep === 2 && (
                <motion.div
                  key="details"
                  className="event-detail__form glass-card"
                  initial={{ opacity: 0, x: -20 }}
                  animate={{ opacity: 1, x: 0 }}
                  exit={{ opacity: 0, x: 20 }}
                >
                  <h3>Your Details</h3>
                  <p className="event-detail__form-subtitle">We&apos;ll send your e-ticket to this email.</p>
                  <div className="event-detail__form-grid">
                    <div className="input-group">
                      <label className="input-label">Full Name</label>
                      <input
                        className="input-field"
                        placeholder="John Doe"
                        value={userInfo.name}
                        onChange={e => updateUserInfo({ name: e.target.value })}
                      />
                    </div>
                    <div className="input-group">
                      <label className="input-label">Email Address</label>
                      <input
                        className="input-field"
                        type="email"
                        placeholder="john@example.com"
                        value={userInfo.email}
                        onChange={e => updateUserInfo({ email: e.target.value })}
                      />
                    </div>
                    <div className="input-group">
                      <label className="input-label">Phone Number</label>
                      <input
                        className="input-field"
                        type="tel"
                        placeholder="+91 98765 43210"
                        value={userInfo.phone}
                        onChange={e => updateUserInfo({ phone: e.target.value })}
                      />
                    </div>
                  </div>
                </motion.div>
              )}

              {/* STEP 3: Payment */}
              {bookingStep === 3 && (
                <motion.div
                  key="payment"
                  className="event-detail__payment glass-card"
                  initial={{ opacity: 0, x: -20 }}
                  animate={{ opacity: 1, x: 0 }}
                  exit={{ opacity: 0, x: 20 }}
                >
                  <h3>Payment</h3>
                  <p className="event-detail__form-subtitle">Choose your payment method.</p>

                  <div className="event-detail__payment-methods">
                    <button
                      className={`event-detail__payment-method ${paymentInfo.method === 'card' ? 'event-detail__payment-method--active' : ''}`}
                      onClick={() => updatePaymentInfo({ method: 'card' })}
                    >
                      <CreditCard size={20} />
                      <span>Credit/Debit Card</span>
                    </button>
                    <button
                      className={`event-detail__payment-method ${paymentInfo.method === 'upi' ? 'event-detail__payment-method--active' : ''}`}
                      onClick={() => updatePaymentInfo({ method: 'upi' })}
                    >
                      <Smartphone size={20} />
                      <span>UPI</span>
                    </button>
                  </div>

                  {paymentInfo.method === 'card' && (
                    <div className="event-detail__form-grid">
                      <div className="input-group" style={{ gridColumn: '1 / -1' }}>
                        <label className="input-label">Card Number</label>
                        <input
                          className="input-field"
                          placeholder="4242 4242 4242 4242"
                          value={paymentInfo.cardNumber}
                          onChange={e => updatePaymentInfo({ cardNumber: e.target.value })}
                        />
                      </div>
                      <div className="input-group">
                        <label className="input-label">Expiry</label>
                        <input
                          className="input-field"
                          placeholder="MM/YY"
                          value={paymentInfo.expiry}
                          onChange={e => updatePaymentInfo({ expiry: e.target.value })}
                        />
                      </div>
                      <div className="input-group">
                        <label className="input-label">CVV</label>
                        <input
                          className="input-field"
                          type="password"
                          placeholder="•••"
                          value={paymentInfo.cvv}
                          onChange={e => updatePaymentInfo({ cvv: e.target.value })}
                        />
                      </div>
                    </div>
                  )}

                  {paymentInfo.method === 'upi' && (
                    <div className="input-group">
                      <label className="input-label">UPI ID</label>
                      <input
                        className="input-field"
                        placeholder="name@paytm"
                        value={paymentInfo.upiId}
                        onChange={e => updatePaymentInfo({ upiId: e.target.value })}
                      />
                    </div>
                  )}

                  {/* Processing Indicator */}
                  {isProcessing && (
                    <div className="event-detail__processing">
                      <Loader size={20} className="event-detail__spinner" />
                      <span>Processing your booking...</span>
                      <div className="event-detail__processing-steps">
                        <span>🔒 Acquiring distributed lock...</span>
                        <span>💾 Writing to PostgreSQL...</span>
                        <span>📨 Publishing to Kafka...</span>
                      </div>
                    </div>
                  )}
                </motion.div>
              )}

              {/* STEP 4: Confirmation */}
              {bookingStep === 4 && (
                <motion.div
                  key="confirmed"
                  className="event-detail__confirmed"
                  initial={{ opacity: 0, scale: 0.9 }}
                  animate={{ opacity: 1, scale: 1 }}
                >
                  <div className="event-detail__confirmed-card glass-card">
                    <div className="event-detail__confirmed-icon">
                      <CheckCircle size={64} />
                    </div>
                    <h2>Booking Confirmed! 🎉</h2>
                    <p className="event-detail__confirmed-id">Booking ID: <strong>{bookingId}</strong></p>

                    <div className="event-detail__ticket glass-card">
                      <div className="event-detail__ticket-header">
                        <Ticket size={20} />
                        <span>E-Ticket</span>
                      </div>
                      <div className="event-detail__ticket-body">
                        <h4>{event.title}</h4>
                        <p>{event.venue}, {event.city}</p>
                        <p>{formatDate(event.date)} · {event.time}</p>
                        <div className="event-detail__ticket-seats">
                          {selectedSeats.map(s => (
                            <span key={s.id} className="badge badge-primary">{s.row}{s.number}</span>
                          ))}
                        </div>
                        <div className="event-detail__ticket-total">
                          Total: {formatPrice(totalAmount)}
                        </div>
                      </div>
                      <div className="event-detail__ticket-qr">
                        <QrCode size={80} />
                        <span>Scan at entry</span>
                      </div>
                    </div>

                    <div className="event-detail__confirmed-actions">
                      <button className="btn btn-primary">
                        <Download size={16} /> Download PDF
                      </button>
                      <button className="btn btn-secondary" onClick={handleNewBooking}>
                        Book Another Event
                      </button>
                    </div>

                    <div className="event-detail__confirmed-flow">
                      <h4>What happened behind the scenes:</h4>
                      <div className="event-detail__flow-steps">
                        <div className="event-detail__flow-step">
                          <span className="event-detail__flow-dot" style={{ background: 'var(--color-accent-primary)' }} />
                          <span>Redis distributed lock acquired on seat IDs</span>
                        </div>
                        <div className="event-detail__flow-step">
                          <span className="event-detail__flow-dot" style={{ background: 'var(--color-accent-secondary)' }} />
                          <span>Booking written to PostgreSQL (SERIALIZABLE isolation)</span>
                        </div>
                        <div className="event-detail__flow-step">
                          <span className="event-detail__flow-dot" style={{ background: 'var(--color-accent-warning)' }} />
                          <span>Event published to Kafka message broker</span>
                        </div>
                        <div className="event-detail__flow-step">
                          <span className="event-detail__flow-dot" style={{ background: 'var(--color-accent-tertiary)' }} />
                          <span>Notification Service generated PDF & sent email</span>
                        </div>
                        <div className="event-detail__flow-step">
                          <span className="event-detail__flow-dot" style={{ background: 'var(--color-accent-success)' }} />
                          <span>Redis lock released for other users</span>
                        </div>
                      </div>
                    </div>
                  </div>
                </motion.div>
              )}
            </AnimatePresence>
          </div>

          {/* Sidebar */}
          {bookingStep < 4 && (
            <aside className="event-detail__sidebar">
              <div className="event-detail__sidebar-card glass-card">
                <h4>Booking Summary</h4>

                <div className="event-detail__sidebar-event">
                  <img src={event.image} alt={event.title} />
                  <div>
                    <span className="event-detail__sidebar-title">{event.title}</span>
                    <span className="event-detail__sidebar-date">{formatDate(event.date)}</span>
                  </div>
                </div>

                {selectedSeats.length > 0 && (
                  <>
                    <div className="event-detail__sidebar-divider" />
                    <div className="event-detail__sidebar-seats">
                      <span className="event-detail__sidebar-label">Seats ({selectedSeats.length})</span>
                      <div className="event-detail__sidebar-seat-list">
                        {selectedSeats.map(s => (
                          <div key={s.id} className="event-detail__sidebar-seat-item">
                            <span>{s.sectionName} — {s.row}{s.number}</span>
                            <span>{formatPrice(s.price)}</span>
                          </div>
                        ))}
                      </div>
                    </div>

                    <div className="event-detail__sidebar-divider" />

                    <div className="event-detail__sidebar-totals">
                      <div className="event-detail__sidebar-row">
                        <span>Subtotal</span>
                        <span>{formatPrice(totalAmount)}</span>
                      </div>
                      <div className="event-detail__sidebar-row">
                        <span>Convenience Fee</span>
                        <span>{formatPrice(Math.round(totalAmount * 0.05))}</span>
                      </div>
                      <div className="event-detail__sidebar-row">
                        <span>GST (18%)</span>
                        <span>{formatPrice(Math.round(totalAmount * 0.18))}</span>
                      </div>
                      <div className="event-detail__sidebar-divider" />
                      <div className="event-detail__sidebar-row event-detail__sidebar-row--total">
                        <span>Total</span>
                        <span>{formatPrice(Math.round(totalAmount * 1.23))}</span>
                      </div>
                    </div>
                  </>
                )}

                {/* Action Buttons */}
                <div className="event-detail__sidebar-actions">
                  {(bookingStep === 0 || bookingStep === 1) && (
                    <button
                      className="btn btn-primary btn-lg"
                      onClick={handleProceedToReview}
                      disabled={selectedSeats.length === 0}
                      style={{ width: '100%' }}
                    >
                      Proceed to Details <ChevronRight size={16} />
                    </button>
                  )}
                  {bookingStep === 2 && (
                    <>
                      <button className="btn btn-secondary" onClick={() => setStep(1)} style={{ width: '100%' }}>
                        <ArrowLeft size={14} /> Back
                      </button>
                      <button
                        className="btn btn-primary btn-lg"
                        onClick={handleProceedToPayment}
                        disabled={!userInfo.name || !userInfo.email || !userInfo.phone}
                        style={{ width: '100%' }}
                      >
                        Proceed to Payment <ChevronRight size={16} />
                      </button>
                    </>
                  )}
                  {bookingStep === 3 && (
                    <>
                      <button className="btn btn-secondary" onClick={() => setStep(2)} style={{ width: '100%' }}>
                        <ArrowLeft size={14} /> Back
                      </button>
                      <button
                        className="btn btn-accent btn-lg"
                        onClick={handleConfirmPayment}
                        disabled={isProcessing}
                        style={{ width: '100%' }}
                      >
                        {isProcessing ? (
                          <><Loader size={16} className="event-detail__spinner" /> Processing...</>
                        ) : (
                          <>Pay {formatPrice(Math.round(totalAmount * 1.23))} <CheckCircle size={16} /></>
                        )}
                      </button>
                    </>
                  )}
                </div>

                {/* Lock Timer Visual */}
                {selectedSeats.length > 0 && bookingStep < 4 && (
                  <div className="event-detail__lock-indicator">
                    <div className="event-detail__lock-dot" />
                    <span>Seats locked via Redis for 10:00 min</span>
                  </div>
                )}
              </div>
            </aside>
          )}
        </div>
      </div>
    </div>
  );
}
