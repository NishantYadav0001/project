import { Link } from 'react-router-dom';
import { Ticket, Globe, MessageCircle, BriefcaseBusiness, Mail, Heart } from 'lucide-react';
import './Footer.css';

export default function Footer() {
  return (
    <footer className="footer">
      <div className="footer__glow" />
      <div className="container">
        <div className="footer__grid">
          {/* Brand */}
          <div className="footer__brand">
            <Link to="/" className="footer__logo">
              <div className="footer__logo-icon">
                <Ticket size={20} />
              </div>
              <span>Book<span className="text-gradient">Now</span></span>
            </Link>
            <p className="footer__desc">
              India&apos;s fastest concurrent ticket booking platform. Built with distributed
              locks, real-time caching, and event-driven architecture.
            </p>
            <div className="footer__socials">
              <a href="#" className="footer__social" aria-label="Website"><Globe size={18} /></a>
              <a href="#" className="footer__social" aria-label="Community"><MessageCircle size={18} /></a>
              <a href="#" className="footer__social" aria-label="Professional network"><BriefcaseBusiness size={18} /></a>
              <a href="#" className="footer__social" aria-label="Email"><Mail size={18} /></a>
            </div>
          </div>

          {/* Links */}
          <div className="footer__links-group">
            <h4 className="footer__links-title">Platform</h4>
            <ul className="footer__links">
              <li><Link to="/events">Browse Events</Link></li>
              <li><Link to="/dashboard">My Bookings</Link></li>
              <li><Link to="/admin">Admin Panel</Link></li>
              <li><a href="#">How It Works</a></li>
            </ul>
          </div>

          <div className="footer__links-group">
            <h4 className="footer__links-title">Tech Stack</h4>
            <ul className="footer__links">
              <li><a href="#">Spring Boot</a></li>
              <li><a href="#">Redis / Redisson</a></li>
              <li><a href="#">PostgreSQL</a></li>
              <li><a href="#">Apache Kafka</a></li>
            </ul>
          </div>

          <div className="footer__links-group">
            <h4 className="footer__links-title">Architecture</h4>
            <ul className="footer__links">
              <li><a href="#">Distributed Locks</a></li>
              <li><a href="#">Event Sourcing</a></li>
              <li><a href="#">Load Testing (k6)</a></li>
              <li><a href="#">Docker Compose</a></li>
            </ul>
          </div>
        </div>

        {/* Bottom */}
        <div className="footer__bottom">
          <p className="footer__copyright">
            © 2027 BookNow. Built with <Heart size={14} fill="var(--color-accent-tertiary)" stroke="var(--color-accent-tertiary)" /> using React + Spring Boot
          </p>
          <div className="footer__tech-badges">
            <span className="footer__tech-badge">React</span>
            <span className="footer__tech-badge">Java</span>
            <span className="footer__tech-badge">Redis</span>
            <span className="footer__tech-badge">Kafka</span>
            <span className="footer__tech-badge">Docker</span>
          </div>
        </div>
      </div>
    </footer>
  );
}
