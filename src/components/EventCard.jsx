import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import { MapPin, Calendar, Clock, Star, Users, ArrowRight } from 'lucide-react';
import './EventCard.css';

export default function EventCard({ event, index = 0 }) {
  const availabilityPercent = (event.availableSeats / event.totalSeats) * 100;
  const isLowAvailability = availabilityPercent < 20;
  const isAlmostSoldOut = availabilityPercent < 5;

  const categoryColors = {
    concert: '--color-accent-primary',
    movie: '--color-accent-tertiary',
    sports: '--color-accent-secondary',
    conference: '--color-accent-warning',
  };

  const formatDate = (dateStr) => {
    return new Date(dateStr).toLocaleDateString('en-IN', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    });
  };

  const formatPrice = (price) => {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      maximumFractionDigits: 0,
    }).format(price);
  };

  return (
    <motion.div
      className="event-card glass-card"
      initial={{ opacity: 0, y: 30 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.5, delay: index * 0.1 }}
      whileHover={{ y: -6 }}
    >
      <Link to={`/events/${event.id}`} className="event-card__link">
        {/* Image */}
        <div className="event-card__image-wrapper">
          <img
            src={event.image}
            alt={event.title}
            className="event-card__image"
            loading="lazy"
          />
          <div className="event-card__image-overlay" />

          {/* Category Badge */}
          <span
            className="event-card__category badge"
            style={{ background: `rgba(var(${categoryColors[event.category]}), 0.15)` }}
          >
            {event.category}
          </span>

          {/* Availability Warning */}
          {isAlmostSoldOut && (
            <span className="event-card__urgency badge badge-danger">
              Almost Sold Out!
            </span>
          )}
          {isLowAvailability && !isAlmostSoldOut && (
            <span className="event-card__urgency badge badge-warning">
              Filling Fast
            </span>
          )}

          {/* Price Tag */}
          <div className="event-card__price">
            {formatPrice(event.priceRange.min)}
            <span> onwards</span>
          </div>
        </div>

        {/* Content */}
        <div className="event-card__content">
          <h3 className="event-card__title">{event.title}</h3>
          <p className="event-card__artist">{event.artist}</p>

          <div className="event-card__meta">
            <div className="event-card__meta-item">
              <MapPin size={14} />
              <span>{event.venue}, {event.city}</span>
            </div>
            <div className="event-card__meta-item">
              <Calendar size={14} />
              <span>{formatDate(event.date)}</span>
            </div>
            <div className="event-card__meta-item">
              <Clock size={14} />
              <span>{event.time} · {event.duration}</span>
            </div>
          </div>

          {/* Tags */}
          <div className="event-card__tags">
            {event.tags.map(tag => (
              <span key={tag} className="event-card__tag">{tag}</span>
            ))}
          </div>

          {/* Footer */}
          <div className="event-card__footer">
            <div className="event-card__stats">
              <div className="event-card__rating">
                <Star size={14} fill="var(--color-accent-warning)" stroke="var(--color-accent-warning)" />
                <span>{event.rating}</span>
              </div>
              <div className="event-card__availability">
                <Users size={14} />
                <span>{event.availableSeats.toLocaleString()} left</span>
              </div>
            </div>
            <div className="event-card__cta">
              Book <ArrowRight size={14} />
            </div>
          </div>

          {/* Availability Bar */}
          <div className="event-card__avail-bar">
            <div
              className={`event-card__avail-fill ${isLowAvailability ? 'event-card__avail-fill--low' : ''}`}
              style={{ width: `${100 - availabilityPercent}%` }}
            />
          </div>
        </div>
      </Link>
    </motion.div>
  );
}
