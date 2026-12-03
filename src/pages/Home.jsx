import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  ArrowRight, Zap, Shield, Clock, Server, Database, Lock,
  MessageSquare, Cpu, BarChart3, Globe, ChevronRight, Star,
  Ticket, Users, TrendingUp
} from 'lucide-react';
import EventCard from '../components/EventCard';
import { events, stats, testimonials } from '../data/events';
import './Home.css';

export default function Home() {
  const [activeArch, setActiveArch] = useState(0);
  const featuredEvents = events.slice(0, 3);

  const archSteps = [
    {
      icon: <Globe size={24} />,
      title: 'User Request',
      desc: 'Thousands of concurrent users hit the API simultaneously requesting the same seats.',
      color: 'var(--color-accent-primary)',
    },
    {
      icon: <Lock size={24} />,
      title: 'Redis Distributed Lock',
      desc: 'Redisson acquires a distributed lock on the seat ID. Only one request can proceed — others are rejected instantly.',
      color: 'var(--color-accent-secondary)',
    },
    {
      icon: <Database size={24} />,
      title: 'PostgreSQL Transaction',
      desc: 'The booking is written to PostgreSQL with SERIALIZABLE isolation level, ensuring absolute data consistency.',
      color: 'var(--color-accent-warning)',
    },
    {
      icon: <MessageSquare size={24} />,
      title: 'Kafka Event Published',
      desc: 'A booking event is published to Kafka. The Notification Service consumes it asynchronously to generate PDF tickets & emails.',
      color: 'var(--color-accent-tertiary)',
    },
  ];

  useEffect(() => {
    const interval = setInterval(() => {
      setActiveArch(prev => (prev + 1) % archSteps.length);
    }, 3000);
    return () => clearInterval(interval);
  }, []);

  return (
    <div className="home">
      {/* ---- HERO ---- */}
      <section className="hero">
        <div className="hero__bg-mesh" />
        <div className="hero__orb hero__orb--1" />
        <div className="hero__orb hero__orb--2" />
        <div className="hero__orb hero__orb--3" />

        <div className="container hero__container">
          <motion.div
            className="hero__content"
            initial={{ opacity: 0, y: 40 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.8, ease: [0.22, 1, 0.36, 1] }}
          >
            <div className="hero__badge badge badge-primary">
              <Zap size={12} /> Powered by Distributed Locks
            </div>

            <h1 className="hero__title">
              Book Tickets at
              <br />
              <span className="text-gradient">Lightning Speed</span>
            </h1>

            <p className="hero__subtitle">
              A high-concurrency ticket booking system built with Spring Boot, Redis, 
              PostgreSQL & Kafka — engineered to prevent double-bookings even under 
              thousands of simultaneous requests.
            </p>

            <div className="hero__actions">
              <Link to="/events" className="btn btn-primary btn-lg">
                Browse Events <ArrowRight size={18} />
              </Link>
              <Link to="/admin" className="btn btn-secondary btn-lg">
                View Architecture <ChevronRight size={18} />
              </Link>
            </div>

            <div className="hero__stats">
              {stats.map((stat, i) => (
                <motion.div
                  key={stat.label}
                  className="hero__stat"
                  initial={{ opacity: 0, y: 20 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ delay: 0.5 + i * 0.1 }}
                >
                  <span className="hero__stat-icon">{stat.icon}</span>
                  <div>
                    <span className="hero__stat-value">{stat.value}</span>
                    <span className="hero__stat-label">{stat.label}</span>
                  </div>
                </motion.div>
              ))}
            </div>
          </motion.div>

          <motion.div
            className="hero__visual"
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            transition={{ duration: 0.8, delay: 0.3 }}
          >
            <div className="hero__card-stack">
              <div className="hero__card hero__card--1 glass-card">
                <div className="hero__card-header">
                  <Lock size={16} className="hero__card-icon hero__card-icon--lock" />
                  <span>Lock Acquired</span>
                </div>
                <div className="hero__card-body">
                  <code>SEAT-A12 locked by user_4829</code>
                  <span className="badge badge-success">✓ Confirmed</span>
                </div>
              </div>
              <div className="hero__card hero__card--2 glass-card">
                <div className="hero__card-header">
                  <Shield size={16} className="hero__card-icon hero__card-icon--shield" />
                  <span>Lock Rejected</span>
                </div>
                <div className="hero__card-body">
                  <code>SEAT-A12 locked by another user</code>
                  <span className="badge badge-danger">✗ Rejected</span>
                </div>
              </div>
              <div className="hero__card hero__card--3 glass-card">
                <div className="hero__card-header">
                  <Cpu size={16} className="hero__card-icon hero__card-icon--cpu" />
                  <span>Kafka Event</span>
                </div>
                <div className="hero__card-body">
                  <code>ticket.pdf → email sent ✓</code>
                  <span className="badge badge-primary">Async</span>
                </div>
              </div>
            </div>
          </motion.div>
        </div>
      </section>

      {/* ---- HOW IT WORKS / ARCHITECTURE ---- */}
      <section className="section arch">
        <div className="container">
          <motion.div
            className="section__header"
            initial={{ opacity: 0, y: 30 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true }}
          >
            <span className="badge badge-primary"><Server size={12} /> System Architecture</span>
            <h2 className="section__title">
              How We Prevent <span className="text-gradient">Double Booking</span>
            </h2>
            <p className="section__subtitle">
              A deep dive into how the system handles thousands of concurrent requests
              without ever double-booking a single seat.
            </p>
          </motion.div>

          <div className="arch__flow">
            {archSteps.map((step, idx) => (
              <motion.div
                key={step.title}
                className={`arch__step glass-card ${activeArch === idx ? 'arch__step--active' : ''}`}
                onClick={() => setActiveArch(idx)}
                initial={{ opacity: 0, x: -20 }}
                whileInView={{ opacity: 1, x: 0 }}
                viewport={{ once: true }}
                transition={{ delay: idx * 0.1 }}
              >
                <div className="arch__step-number" style={{ background: step.color }}>
                  {idx + 1}
                </div>
                <div className="arch__step-icon" style={{ color: step.color }}>
                  {step.icon}
                </div>
                <div className="arch__step-content">
                  <h4>{step.title}</h4>
                  <p>{step.desc}</p>
                </div>
                {idx < archSteps.length - 1 && (
                  <div className="arch__step-connector" />
                )}
              </motion.div>
            ))}
          </div>

          {/* Tech Cards */}
          <div className="arch__tech-grid">
            {[
              {
                icon: <Lock size={28} />,
                title: 'Redisson Distributed Lock',
                desc: 'Atomic lock on seat IDs in Redis ensures only one request wins the race condition.',
                gradient: 'var(--gradient-primary)',
              },
              {
                icon: <Database size={28} />,
                title: 'PostgreSQL SERIALIZABLE',
                desc: 'The strictest isolation level prevents phantom reads and guarantees booking integrity.',
                gradient: 'var(--gradient-secondary)',
              },
              {
                icon: <Zap size={28} />,
                title: 'Redis Cache Layer',
                desc: 'Seat availability reads hit Redis cache, keeping PostgreSQL free for write transactions.',
                gradient: 'var(--gradient-accent)',
              },
              {
                icon: <MessageSquare size={28} />,
                title: 'Kafka Async Events',
                desc: 'PDF generation & email notifications are handled asynchronously via message broker.',
                gradient: 'linear-gradient(135deg, #fdcb6e, #e17055)',
              },
              {
                icon: <BarChart3 size={28} />,
                title: 'k6 Load Testing',
                desc: 'Stress tested with 10,000 concurrent virtual users to prove zero double-bookings.',
                gradient: 'linear-gradient(135deg, #00b894, #55efc4)',
              },
              {
                icon: <Server size={28} />,
                title: 'Docker Containers',
                desc: 'All microservices, databases, and broker containerized with Docker Compose.',
                gradient: 'linear-gradient(135deg, #0984e3, #74b9ff)',
              },
            ].map((tech, idx) => (
              <motion.div
                key={tech.title}
                className="arch__tech-card glass-card"
                initial={{ opacity: 0, y: 30 }}
                whileInView={{ opacity: 1, y: 0 }}
                viewport={{ once: true }}
                transition={{ delay: idx * 0.08 }}
                whileHover={{ y: -4 }}
              >
                <div className="arch__tech-icon" style={{ background: tech.gradient }}>
                  {tech.icon}
                </div>
                <h4>{tech.title}</h4>
                <p>{tech.desc}</p>
              </motion.div>
            ))}
          </div>
        </div>
      </section>

      {/* ---- FEATURED EVENTS ---- */}
      <section className="section featured">
        <div className="container">
          <motion.div
            className="section__header"
            initial={{ opacity: 0, y: 30 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true }}
          >
            <span className="badge badge-primary"><Ticket size={12} /> Trending Now</span>
            <h2 className="section__title">
              Featured <span className="text-gradient">Events</span>
            </h2>
            <p className="section__subtitle">
              Discover the hottest events happening near you. Book instantly with real-time
              seat availability.
            </p>
          </motion.div>

          <div className="featured__grid">
            {featuredEvents.map((event, idx) => (
              <EventCard key={event.id} event={event} index={idx} />
            ))}
          </div>

          <div className="featured__cta">
            <Link to="/events" className="btn btn-secondary btn-lg">
              View All Events <ArrowRight size={18} />
            </Link>
          </div>
        </div>
      </section>

      {/* ---- LIVE CONCURRENCY DEMO ---- */}
      <section className="section demo">
        <div className="container">
          <motion.div
            className="section__header"
            initial={{ opacity: 0, y: 30 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true }}
          >
            <span className="badge badge-success"><TrendingUp size={12} /> Live Simulation</span>
            <h2 className="section__title">
              Concurrency in <span className="text-gradient-teal">Action</span>
            </h2>
            <p className="section__subtitle">
              Watch how the system handles two users trying to book the same seat simultaneously.
            </p>
          </motion.div>

          <ConcurrencyDemo />
        </div>
      </section>

      {/* ---- TESTIMONIALS ---- */}
      <section className="section testimonials">
        <div className="container">
          <motion.div
            className="section__header"
            initial={{ opacity: 0, y: 30 }}
            whileInView={{ opacity: 1, y: 0 }}
            viewport={{ once: true }}
          >
            <span className="badge badge-warning"><Star size={12} /> Reviews</span>
            <h2 className="section__title">
              Loved by <span className="text-gradient-pink">Thousands</span>
            </h2>
          </motion.div>

          <div className="testimonials__grid">
            {testimonials.map((t, idx) => (
              <motion.div
                key={t.id}
                className="testimonial-card glass-card"
                initial={{ opacity: 0, y: 30 }}
                whileInView={{ opacity: 1, y: 0 }}
                viewport={{ once: true }}
                transition={{ delay: idx * 0.1 }}
              >
                <div className="testimonial-card__stars">
                  {[...Array(t.rating)].map((_, i) => (
                    <Star key={i} size={14} fill="var(--color-accent-warning)" stroke="var(--color-accent-warning)" />
                  ))}
                </div>
                <p className="testimonial-card__text">&ldquo;{t.text}&rdquo;</p>
                <div className="testimonial-card__author">
                  <span className="testimonial-card__avatar">{t.avatar}</span>
                  <div>
                    <span className="testimonial-card__name">{t.name}</span>
                    <span className="testimonial-card__event">{t.event}</span>
                  </div>
                </div>
              </motion.div>
            ))}
          </div>
        </div>
      </section>

      {/* ---- CTA ---- */}
      <section className="section cta">
        <div className="container">
          <motion.div
            className="cta__card"
            initial={{ opacity: 0, scale: 0.95 }}
            whileInView={{ opacity: 1, scale: 1 }}
            viewport={{ once: true }}
          >
            <div className="cta__glow" />
            <h2 className="cta__title">Ready to Experience the Future of Booking?</h2>
            <p className="cta__subtitle">
              Explore events, pick your seats, and book instantly — with zero fear of double-bookings.
            </p>
            <div className="cta__actions">
              <Link to="/events" className="btn btn-primary btn-lg">
                Start Booking <ArrowRight size={18} />
              </Link>
              <Link to="/admin" className="btn btn-secondary btn-lg">
                View System Dashboard
              </Link>
            </div>
          </motion.div>
        </div>
      </section>
    </div>
  );
}

/* ---- Concurrency Demo Component ---- */
function ConcurrencyDemo() {
  const [step, setStep] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);

  const steps = [
    {
      user1: { status: 'requesting', msg: 'POST /api/book { seat: "A12" }' },
      user2: { status: 'requesting', msg: 'POST /api/book { seat: "A12" }' },
      redis: 'Waiting...',
      result: '',
    },
    {
      user1: { status: 'locked', msg: 'Lock acquired ✓' },
      user2: { status: 'waiting', msg: 'Attempting lock...' },
      redis: 'SETNX seat:A12 → user1 ✓',
      result: '',
    },
    {
      user1: { status: 'processing', msg: 'Writing to PostgreSQL...' },
      user2: { status: 'rejected', msg: 'Lock failed ✗ — Seat taken!' },
      redis: 'SETNX seat:A12 → user2 ✗ (exists)',
      result: '',
    },
    {
      user1: { status: 'success', msg: 'Booking confirmed! 🎫' },
      user2: { status: 'error', msg: 'Please choose another seat.' },
      redis: 'DEL seat:A12 (lock released)',
      result: '✅ Zero double-bookings. System integrity preserved.',
    },
  ];

  useEffect(() => {
    if (isPlaying && step < steps.length - 1) {
      const timer = setTimeout(() => setStep(s => s + 1), 1500);
      return () => clearTimeout(timer);
    }
    if (step >= steps.length - 1) setIsPlaying(false);
  }, [step, isPlaying]);

  const handlePlay = () => {
    setStep(0);
    setIsPlaying(true);
  };

  const currentStep = steps[step];

  return (
    <div className="demo__container glass-card">
      <div className="demo__header">
        <h4>Race Condition Simulation</h4>
        <button className="btn btn-accent btn-sm" onClick={handlePlay}>
          {isPlaying ? '▶ Playing...' : '▶ Run Simulation'}
        </button>
      </div>

      <div className="demo__grid">
        {/* User 1 */}
        <motion.div
          className={`demo__user demo__user--1 demo__user--${currentStep.user1.status}`}
          animate={{ scale: step > 0 ? [1, 1.02, 1] : 1 }}
        >
          <div className="demo__user-header">
            <Users size={16} />
            <span>User 1 (Mumbai)</span>
          </div>
          <div className="demo__user-msg">
            <code>{currentStep.user1.msg}</code>
          </div>
        </motion.div>

        {/* Redis */}
        <motion.div
          className="demo__redis"
          animate={{ scale: step > 0 ? [1, 1.02, 1] : 1 }}
        >
          <div className="demo__redis-header">
            <Lock size={16} />
            <span>Redis Lock</span>
          </div>
          <code className="demo__redis-cmd">{currentStep.redis}</code>
        </motion.div>

        {/* User 2 */}
        <motion.div
          className={`demo__user demo__user--2 demo__user--${currentStep.user2.status}`}
          animate={{ scale: step > 0 ? [1, 1.02, 1] : 1 }}
        >
          <div className="demo__user-header">
            <Users size={16} />
            <span>User 2 (Delhi)</span>
          </div>
          <div className="demo__user-msg">
            <code>{currentStep.user2.msg}</code>
          </div>
        </motion.div>
      </div>

      {/* Progress */}
      <div className="demo__progress">
        {steps.map((_, idx) => (
          <div
            key={idx}
            className={`demo__progress-step ${idx <= step ? 'demo__progress-step--active' : ''}`}
          />
        ))}
      </div>

      {/* Result */}
      {currentStep.result && (
        <motion.div
          className="demo__result"
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
        >
          {currentStep.result}
        </motion.div>
      )}
    </div>
  );
}
