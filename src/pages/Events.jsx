import { useState, useMemo } from 'react';
import { motion } from 'framer-motion';
import { Search, SlidersHorizontal, X } from 'lucide-react';
import EventCard from '../components/EventCard';
import { events, categories, cities } from '../data/events';
import './Events.css';

export default function Events() {
  const [searchQuery, setSearchQuery] = useState('');
  const [activeCategory, setActiveCategory] = useState('all');
  const [activeCity, setActiveCity] = useState('All Cities');
  const [sortBy, setSortBy] = useState('date');
  const [showFilters, setShowFilters] = useState(false);

  const filteredEvents = useMemo(() => {
    let result = [...events];

    // Search
    if (searchQuery) {
      const q = searchQuery.toLowerCase();
      result = result.filter(e =>
        e.title.toLowerCase().includes(q) ||
        e.artist.toLowerCase().includes(q) ||
        e.venue.toLowerCase().includes(q) ||
        e.city.toLowerCase().includes(q) ||
        e.tags.some(t => t.toLowerCase().includes(q))
      );
    }

    // Category
    if (activeCategory !== 'all') {
      result = result.filter(e => e.category === activeCategory);
    }

    // City
    if (activeCity !== 'All Cities') {
      result = result.filter(e => e.city === activeCity);
    }

    // Sort
    switch (sortBy) {
      case 'date':
        result.sort((a, b) => new Date(a.date) - new Date(b.date));
        break;
      case 'price-low':
        result.sort((a, b) => a.priceRange.min - b.priceRange.min);
        break;
      case 'price-high':
        result.sort((a, b) => b.priceRange.min - a.priceRange.min);
        break;
      case 'popularity':
        result.sort((a, b) => b.rating - a.rating);
        break;
      case 'availability':
        result.sort((a, b) => a.availableSeats - b.availableSeats);
        break;
    }

    return result;
  }, [searchQuery, activeCategory, activeCity, sortBy]);

  const hasActiveFilters = activeCategory !== 'all' || activeCity !== 'All Cities' || searchQuery;

  return (
    <div className="events-page">
      {/* Header */}
      <section className="events-page__header">
        <div className="container">
          <motion.div
            initial={{ opacity: 0, y: 30 }}
            animate={{ opacity: 1, y: 0 }}
          >
            <h1 className="events-page__title">
              Discover <span className="text-gradient">Events</span>
            </h1>
            <p className="events-page__subtitle">
              Find and book tickets for concerts, movies, sports, and conferences across India.
            </p>
          </motion.div>

          {/* Search Bar */}
          <motion.div
            className="events-page__search glass-card"
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.2 }}
          >
            <Search size={20} className="events-page__search-icon" />
            <input
              type="text"
              className="events-page__search-input"
              placeholder="Search events, artists, venues, cities..."
              value={searchQuery}
              onChange={e => setSearchQuery(e.target.value)}
            />
            {searchQuery && (
              <button className="events-page__search-clear" onClick={() => setSearchQuery('')}>
                <X size={16} />
              </button>
            )}
            <button
              className={`btn btn-sm ${showFilters ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => setShowFilters(!showFilters)}
            >
              <SlidersHorizontal size={14} /> Filters
            </button>
          </motion.div>
        </div>
      </section>

      <div className="container">
        {/* Filters */}
        <motion.div
          className={`events-page__filters ${showFilters ? 'events-page__filters--open' : ''}`}
          initial={false}
          animate={{ height: showFilters ? 'auto' : 0, opacity: showFilters ? 1 : 0 }}
        >
          <div className="events-page__filters-inner">
            {/* Categories */}
            <div className="events-page__filter-group">
              <span className="events-page__filter-label">Category</span>
              <div className="events-page__filter-options">
                {categories.map(cat => (
                  <button
                    key={cat.id}
                    className={`events-page__filter-btn ${activeCategory === cat.id ? 'events-page__filter-btn--active' : ''}`}
                    onClick={() => setActiveCategory(cat.id)}
                  >
                    <span>{cat.icon}</span> {cat.label}
                  </button>
                ))}
              </div>
            </div>

            {/* Cities */}
            <div className="events-page__filter-group">
              <span className="events-page__filter-label">City</span>
              <div className="events-page__filter-options">
                {cities.map(city => (
                  <button
                    key={city}
                    className={`events-page__filter-btn ${activeCity === city ? 'events-page__filter-btn--active' : ''}`}
                    onClick={() => setActiveCity(city)}
                  >
                    {city}
                  </button>
                ))}
              </div>
            </div>

            {/* Sort */}
            <div className="events-page__filter-group">
              <span className="events-page__filter-label">Sort By</span>
              <select
                className="events-page__sort-select input-field"
                value={sortBy}
                onChange={e => setSortBy(e.target.value)}
              >
                <option value="date">Date (Earliest)</option>
                <option value="price-low">Price (Low → High)</option>
                <option value="price-high">Price (High → Low)</option>
                <option value="popularity">Popularity</option>
                <option value="availability">Availability</option>
              </select>
            </div>
          </div>
        </motion.div>

        {/* Active Filters */}
        {hasActiveFilters && (
          <div className="events-page__active-filters">
            {activeCategory !== 'all' && (
              <span className="events-page__active-filter badge badge-primary">
                {categories.find(c => c.id === activeCategory)?.label}
                <button onClick={() => setActiveCategory('all')}>×</button>
              </span>
            )}
            {activeCity !== 'All Cities' && (
              <span className="events-page__active-filter badge badge-primary">
                {activeCity}
                <button onClick={() => setActiveCity('All Cities')}>×</button>
              </span>
            )}
            {searchQuery && (
              <span className="events-page__active-filter badge badge-primary">
                &ldquo;{searchQuery}&rdquo;
                <button onClick={() => setSearchQuery('')}>×</button>
              </span>
            )}
            <button
              className="events-page__clear-all"
              onClick={() => {
                setActiveCategory('all');
                setActiveCity('All Cities');
                setSearchQuery('');
              }}
            >
              Clear All
            </button>
          </div>
        )}

        {/* Results Count */}
        <div className="events-page__results-info">
          <span>{filteredEvents.length} event{filteredEvents.length !== 1 ? 's' : ''} found</span>
        </div>

        {/* Events Grid */}
        {filteredEvents.length > 0 ? (
          <div className="events-page__grid">
            {filteredEvents.map((event, idx) => (
              <EventCard key={event.id} event={event} index={idx} />
            ))}
          </div>
        ) : (
          <div className="events-page__empty">
            <span className="events-page__empty-icon">🔍</span>
            <h3>No events found</h3>
            <p>Try adjusting your filters or search query.</p>
            <button
              className="btn btn-secondary"
              onClick={() => {
                setActiveCategory('all');
                setActiveCity('All Cities');
                setSearchQuery('');
              }}
            >
              Reset Filters
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
