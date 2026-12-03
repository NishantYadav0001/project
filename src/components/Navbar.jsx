import { useState, useEffect } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { motion, AnimatePresence } from 'framer-motion';
import { Menu, X, Ticket, User, Bell, Search } from 'lucide-react';
import { useBooking } from '../context/BookingContext';
import './Navbar.css';

export default function Navbar() {
  const [isScrolled, setIsScrolled] = useState(false);
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [showNotifications, setShowNotifications] = useState(false);
  const location = useLocation();
  const { notifications, dismissNotification, bookings } = useBooking();

  useEffect(() => {
    const handleScroll = () => setIsScrolled(window.scrollY > 20);
    window.addEventListener('scroll', handleScroll);
    return () => window.removeEventListener('scroll', handleScroll);
  }, []);

  useEffect(() => {
    setIsMobileOpen(false);
  }, [location]);

  const navLinks = [
    { path: '/', label: 'Home' },
    { path: '/events', label: 'Events' },
    { path: '/dashboard', label: 'Dashboard' },
    { path: '/admin', label: 'Admin' },
  ];

  return (
    <nav className={`navbar ${isScrolled ? 'navbar--scrolled' : ''}`}>
      <div className="navbar__container container">
        {/* Logo */}
        <Link to="/" className="navbar__logo">
          <div className="navbar__logo-icon">
            <Ticket size={22} />
          </div>
          <span className="navbar__logo-text">
            Book<span className="text-gradient">Now</span>
          </span>
        </Link>

        {/* Desktop Nav */}
        <div className="navbar__links">
          {navLinks.map(link => (
            <Link
              key={link.path}
              to={link.path}
              className={`navbar__link ${location.pathname === link.path ? 'navbar__link--active' : ''}`}
            >
              {link.label}
              {location.pathname === link.path && (
                <motion.div className="navbar__link-indicator" layoutId="navIndicator" />
              )}
            </Link>
          ))}
        </div>

        {/* Right Actions */}
        <div className="navbar__actions">
          <Link to="/events" className="navbar__search-btn btn-icon glass">
            <Search size={18} />
          </Link>

          <div className="navbar__notification-wrapper">
            <button
              className="navbar__notification-btn btn-icon glass"
              onClick={() => setShowNotifications(!showNotifications)}
            >
              <Bell size={18} />
              {notifications.length > 0 && (
                <span className="navbar__notification-badge">{notifications.length}</span>
              )}
            </button>

            <AnimatePresence>
              {showNotifications && (
                <motion.div
                  className="navbar__notification-dropdown glass-card"
                  initial={{ opacity: 0, y: -10, scale: 0.95 }}
                  animate={{ opacity: 1, y: 0, scale: 1 }}
                  exit={{ opacity: 0, y: -10, scale: 0.95 }}
                >
                  <div className="navbar__notification-header">
                    <h4>Notifications</h4>
                    <span className="badge badge-primary">{notifications.length}</span>
                  </div>
                  {notifications.length === 0 ? (
                    <p className="navbar__notification-empty">No notifications</p>
                  ) : (
                    <div className="navbar__notification-list">
                      {notifications.slice(0, 5).map(n => (
                        <div key={n.id} className={`navbar__notification-item navbar__notification-item--${n.type}`}>
                          <p>{n.message}</p>
                          <button onClick={() => dismissNotification(n.id)}>×</button>
                        </div>
                      ))}
                    </div>
                  )}
                </motion.div>
              )}
            </AnimatePresence>
          </div>

          <Link to="/dashboard" className="navbar__user-btn">
            <div className="navbar__user-avatar">
              <User size={16} />
            </div>
            {bookings.length > 0 && (
              <span className="navbar__booking-count">{bookings.length}</span>
            )}
          </Link>

          {/* Mobile Toggle */}
          <button className="navbar__mobile-toggle" onClick={() => setIsMobileOpen(!isMobileOpen)}>
            {isMobileOpen ? <X size={22} /> : <Menu size={22} />}
          </button>
        </div>
      </div>

      {/* Mobile Menu */}
      <AnimatePresence>
        {isMobileOpen && (
          <motion.div
            className="navbar__mobile-menu"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
          >
            {navLinks.map(link => (
              <Link
                key={link.path}
                to={link.path}
                className={`navbar__mobile-link ${location.pathname === link.path ? 'navbar__mobile-link--active' : ''}`}
              >
                {link.label}
              </Link>
            ))}
          </motion.div>
        )}
      </AnimatePresence>
    </nav>
  );
}
