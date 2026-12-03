import { useState, useMemo, useEffect } from 'react';
import { motion } from 'framer-motion';
import { useBooking } from '../context/BookingContext';
import { generateSeats } from '../data/events';
import './SeatMap.css';

export default function SeatMap({ event }) {
  const { selectedSection, selectSection, selectedSeats, toggleSeat } = useBooking();
  const [hoveredSeat, setHoveredSeat] = useState(null);

  // Generate seats when section is selected
  const seats = useMemo(() => {
    if (!selectedSection) return [];
    return generateSeats(selectedSection);
  }, [selectedSection]);

  // Group seats by row
  const seatsByRow = useMemo(() => {
    const grouped = {};
    seats.forEach(seat => {
      if (!grouped[seat.row]) grouped[seat.row] = [];
      grouped[seat.row].push(seat);
    });
    return grouped;
  }, [seats]);

  const formatPrice = (price) => {
    return new Intl.NumberFormat('en-IN', {
      style: 'currency',
      currency: 'INR',
      maximumFractionDigits: 0,
    }).format(price);
  };

  return (
    <div className="seat-map">
      {/* Section Selector */}
      <div className="seat-map__sections">
        <h3 className="seat-map__sections-title">Select Section</h3>
        <div className="seat-map__section-grid">
          {event.sections.map((section, idx) => (
            <motion.button
              key={section.id}
              className={`seat-map__section-btn glass-card ${selectedSection?.id === section.id ? 'seat-map__section-btn--active' : ''}`}
              onClick={() => selectSection(section)}
              initial={{ opacity: 0, y: 20 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ delay: idx * 0.05 }}
              whileHover={{ scale: 1.02 }}
              whileTap={{ scale: 0.98 }}
            >
              <div className="seat-map__section-header">
                <span className="seat-map__section-name">{section.name}</span>
                <span className="seat-map__section-price">{formatPrice(section.price)}</span>
              </div>
              <div className="seat-map__section-info">
                <span className={`seat-map__section-avail ${section.available < 10 ? 'seat-map__section-avail--low' : ''}`}>
                  {section.available} seats left
                </span>
              </div>
              <div className="seat-map__section-bar">
                <div
                  className="seat-map__section-bar-fill"
                  style={{ width: `${(1 - section.available / (section.rows * section.seatsPerRow)) * 100}%` }}
                />
              </div>
            </motion.button>
          ))}
        </div>
      </div>

      {/* Seat Grid */}
      {selectedSection && (
        <motion.div
          className="seat-map__grid-container"
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
        >
          {/* Stage / Screen */}
          <div className="seat-map__stage">
            <div className="seat-map__stage-shape">
              {event.category === 'movie' ? '🎬 SCREEN' : '🎤 STAGE'}
            </div>
          </div>

          {/* Legend */}
          <div className="seat-map__legend">
            <div className="seat-map__legend-item">
              <div className="seat-map__legend-color seat-map__legend-color--available" />
              <span>Available</span>
            </div>
            <div className="seat-map__legend-item">
              <div className="seat-map__legend-color seat-map__legend-color--selected" />
              <span>Selected</span>
            </div>
            <div className="seat-map__legend-item">
              <div className="seat-map__legend-color seat-map__legend-color--booked" />
              <span>Booked</span>
            </div>
            <div className="seat-map__legend-item">
              <div className="seat-map__legend-color seat-map__legend-color--locked" />
              <span>Locked (by other user)</span>
            </div>
          </div>

          {/* Seats */}
          <div className="seat-map__grid">
            {Object.entries(seatsByRow).map(([row, rowSeats]) => (
              <div key={row} className="seat-map__row">
                <span className="seat-map__row-label">{row}</span>
                <div className="seat-map__row-seats">
                  {rowSeats.map(seat => {
                    const isSelected = selectedSeats.find(s => s.id === seat.id);
                    const isBooked = seat.status === 'booked';
                    const isHovered = hoveredSeat === seat.id;

                    return (
                      <motion.button
                        key={seat.id}
                        className={`seat-map__seat ${isSelected ? 'seat-map__seat--selected' : ''} ${isBooked ? 'seat-map__seat--booked' : ''}`}
                        onClick={() => !isBooked && toggleSeat(seat)}
                        onMouseEnter={() => setHoveredSeat(seat.id)}
                        onMouseLeave={() => setHoveredSeat(null)}
                        disabled={isBooked}
                        whileHover={!isBooked ? { scale: 1.3 } : {}}
                        whileTap={!isBooked ? { scale: 0.9 } : {}}
                        title={`${seat.row}${seat.number} - ${formatPrice(seat.price)}`}
                      />
                    );
                  })}
                </div>
                <span className="seat-map__row-label">{row}</span>
              </div>
            ))}
          </div>

          {/* Tooltip */}
          {hoveredSeat && (
            <div className="seat-map__tooltip">
              Seat {hoveredSeat.split('-').slice(1).join('')} · {formatPrice(selectedSection.price)}
            </div>
          )}
        </motion.div>
      )}

      {/* Selected Seats Summary */}
      {selectedSeats.length > 0 && (
        <motion.div
          className="seat-map__summary glass-card"
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
        >
          <div className="seat-map__summary-header">
            <h4>Selected Seats ({selectedSeats.length}/6)</h4>
            <span className="seat-map__summary-total">
              {formatPrice(selectedSeats.reduce((sum, s) => sum + s.price, 0))}
            </span>
          </div>
          <div className="seat-map__summary-seats">
            {selectedSeats.map(seat => (
              <div key={seat.id} className="seat-map__summary-seat">
                <span>{seat.row}{seat.number}</span>
                <span className="seat-map__summary-seat-price">{formatPrice(seat.price)}</span>
                <button
                  className="seat-map__summary-remove"
                  onClick={() => toggleSeat(seat)}
                >
                  ×
                </button>
              </div>
            ))}
          </div>
        </motion.div>
      )}
    </div>
  );
}
