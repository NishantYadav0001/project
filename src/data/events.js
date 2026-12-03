// Mock event data for the booking platform
export const events = [
  {
    id: 'evt-001',
    title: 'Coldplay: Music of the Spheres',
    category: 'concert',
    artist: 'Coldplay',
    venue: 'DY Patil Stadium',
    city: 'Mumbai',
    date: '2027-01-18',
    time: '19:00',
    duration: '3h',
    image: 'https://images.unsplash.com/photo-1540039155733-5bb30b53aa14?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1501281668745-f7f57925c3b4?w=1200&q=80',
    priceRange: { min: 2500, max: 35000 },
    totalSeats: 5000,
    availableSeats: 1247,
    rating: 4.9,
    tags: ['Rock', 'Pop', 'Live Music'],
    description: 'Experience the electrifying energy of Coldplay live! The Music of the Spheres World Tour brings their iconic sound and breathtaking visual spectacle to Mumbai. Sing along to classics like "Fix You", "Yellow", and "Viva la Vida" under a canopy of stars and lasers.',
    sections: [
      { id: 'vip', name: 'VIP Lounge', price: 35000, rows: 3, seatsPerRow: 10, available: 8 },
      { id: 'platinum', name: 'Platinum', price: 15000, rows: 5, seatsPerRow: 15, available: 32 },
      { id: 'gold', name: 'Gold', price: 8000, rows: 8, seatsPerRow: 20, available: 67 },
      { id: 'silver', name: 'Silver', price: 4500, rows: 10, seatsPerRow: 25, available: 140 },
      { id: 'general', name: 'General', price: 2500, rows: 15, seatsPerRow: 30, available: 1000 },
    ],
  },
  {
    id: 'evt-002',
    title: 'Avengers: Secret Wars',
    category: 'movie',
    artist: 'Marvel Studios',
    venue: 'PVR IMAX',
    city: 'Delhi',
    date: '2027-02-14',
    time: '18:30',
    duration: '2h 45m',
    image: 'https://images.unsplash.com/photo-1489599849927-2ee91cede3ba?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1536440136628-849c177e76a1?w=1200&q=80',
    priceRange: { min: 350, max: 1500 },
    totalSeats: 300,
    availableSeats: 89,
    rating: 4.7,
    tags: ['Action', 'Sci-Fi', 'IMAX'],
    description: 'The epic conclusion to the Multiverse Saga! Watch the Avengers assemble one final time against the ultimate threat in stunning IMAX. Premium recliner seats available for the ultimate cinematic experience.',
    sections: [
      { id: 'recliner', name: 'Recliner', price: 1500, rows: 2, seatsPerRow: 8, available: 4 },
      { id: 'premium', name: 'Premium', price: 800, rows: 4, seatsPerRow: 12, available: 20 },
      { id: 'classic', name: 'Classic', price: 500, rows: 6, seatsPerRow: 15, available: 35 },
      { id: 'value', name: 'Value', price: 350, rows: 5, seatsPerRow: 12, available: 30 },
    ],
  },
  {
    id: 'evt-003',
    title: 'IPL Final 2027',
    category: 'sports',
    artist: 'BCCI',
    venue: 'Narendra Modi Stadium',
    city: 'Ahmedabad',
    date: '2027-05-28',
    time: '19:30',
    duration: '4h',
    image: 'https://images.unsplash.com/photo-1540747913346-19e32dc3e97e?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1531415074968-036ba1b575da?w=1200&q=80',
    priceRange: { min: 1500, max: 50000 },
    totalSeats: 8000,
    availableSeats: 2341,
    rating: 4.8,
    tags: ['Cricket', 'IPL', 'Final'],
    description: 'Witness cricket history at the world\'s largest stadium! The IPL 2027 Final promises edge-of-your-seat action, electrifying atmosphere, and the crowning of a new champion. Don\'t miss the biggest cricket event of the year.',
    sections: [
      { id: 'corporate-box', name: 'Corporate Box', price: 50000, rows: 2, seatsPerRow: 6, available: 3 },
      { id: 'pavilion', name: 'Pavilion Stand', price: 15000, rows: 6, seatsPerRow: 20, available: 45 },
      { id: 'east-stand', name: 'East Stand', price: 5000, rows: 10, seatsPerRow: 30, available: 200 },
      { id: 'west-stand', name: 'West Stand', price: 3000, rows: 10, seatsPerRow: 30, available: 350 },
      { id: 'north-stand', name: 'North Stand', price: 1500, rows: 15, seatsPerRow: 40, available: 1743 },
    ],
  },
  {
    id: 'evt-004',
    title: 'Arijit Singh Live',
    category: 'concert',
    artist: 'Arijit Singh',
    venue: 'MMRDA Grounds',
    city: 'Mumbai',
    date: '2027-03-08',
    time: '20:00',
    duration: '3h 30m',
    image: 'https://images.unsplash.com/photo-1493225457124-a3eb161ffa5f?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=1200&q=80',
    priceRange: { min: 1999, max: 25000 },
    totalSeats: 6000,
    availableSeats: 3200,
    rating: 4.9,
    tags: ['Bollywood', 'Romantic', 'Live Music'],
    description: 'India\'s most beloved vocalist performs his greatest hits live! From "Tum Hi Ho" to "Kesariya", experience the magic of Arijit Singh\'s soulful voice under the open sky. An unforgettable evening of music and emotion.',
    sections: [
      { id: 'fan-pit', name: 'Fan Pit', price: 25000, rows: 3, seatsPerRow: 12, available: 10 },
      { id: 'gold', name: 'Gold', price: 8000, rows: 6, seatsPerRow: 20, available: 55 },
      { id: 'silver', name: 'Silver', price: 4000, rows: 10, seatsPerRow: 25, available: 135 },
      { id: 'bronze', name: 'Bronze', price: 1999, rows: 15, seatsPerRow: 30, available: 3000 },
    ],
  },
  {
    id: 'evt-005',
    title: 'TechCrunch Disrupt India',
    category: 'conference',
    artist: 'TechCrunch',
    venue: 'HICC',
    city: 'Hyderabad',
    date: '2027-04-10',
    time: '09:00',
    duration: '8h',
    image: 'https://images.unsplash.com/photo-1540575467063-178a50c2df87?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1505373877841-8d25f7d46678?w=1200&q=80',
    priceRange: { min: 5000, max: 50000 },
    totalSeats: 2000,
    availableSeats: 876,
    rating: 4.6,
    tags: ['Tech', 'Startup', 'Networking'],
    description: 'The world\'s leading startup conference comes to India! Connect with founders, VCs, and tech leaders. Featuring keynotes from industry giants, startup battles, and unparalleled networking opportunities.',
    sections: [
      { id: 'vvip', name: 'VVIP All-Access', price: 50000, rows: 2, seatsPerRow: 10, available: 5 },
      { id: 'premium', name: 'Premium', price: 20000, rows: 4, seatsPerRow: 15, available: 22 },
      { id: 'standard', name: 'Standard', price: 10000, rows: 8, seatsPerRow: 20, available: 100 },
      { id: 'general', name: 'General Admission', price: 5000, rows: 12, seatsPerRow: 25, available: 749 },
    ],
  },
  {
    id: 'evt-006',
    title: 'Dune: Part Three',
    category: 'movie',
    artist: 'Warner Bros.',
    venue: 'INOX Megaplex',
    city: 'Bangalore',
    date: '2027-06-20',
    time: '20:00',
    duration: '2h 50m',
    image: 'https://images.unsplash.com/photo-1478720568477-152d9b164e26?w=800&q=80',
    banner: 'https://images.unsplash.com/photo-1524712245354-2c4e5e7121c0?w=1200&q=80',
    priceRange: { min: 300, max: 1200 },
    totalSeats: 250,
    availableSeats: 134,
    rating: 4.8,
    tags: ['Sci-Fi', 'Action', 'IMAX'],
    description: 'Denis Villeneuve\'s epic conclusion to the Dune saga. Experience the breathtaking visuals and immersive sound design in IMAX. The desert planet Arrakis awaits.',
    sections: [
      { id: 'recliner', name: 'Recliner', price: 1200, rows: 2, seatsPerRow: 6, available: 3 },
      { id: 'premium', name: 'Premium', price: 700, rows: 4, seatsPerRow: 10, available: 18 },
      { id: 'classic', name: 'Classic', price: 450, rows: 5, seatsPerRow: 14, available: 43 },
      { id: 'economy', name: 'Economy', price: 300, rows: 5, seatsPerRow: 14, available: 70 },
    ],
  },
];

export const categories = [
  { id: 'all', label: 'All Events', icon: '🎯' },
  { id: 'concert', label: 'Concerts', icon: '🎵' },
  { id: 'movie', label: 'Movies', icon: '🎬' },
  { id: 'sports', label: 'Sports', icon: '🏏' },
  { id: 'conference', label: 'Conferences', icon: '💼' },
];

export const cities = ['All Cities', 'Mumbai', 'Delhi', 'Bangalore', 'Hyderabad', 'Ahmedabad'];

export const testimonials = [
  {
    id: 1,
    name: 'Priya Sharma',
    avatar: '👩‍💼',
    rating: 5,
    text: 'BookNow made getting concert tickets so seamless! The real-time seat map is incredible — I could pick exactly where I wanted to sit.',
    event: 'Arijit Singh Live',
  },
  {
    id: 2,
    name: 'Rahul Verma',
    avatar: '👨‍💻',
    rating: 5,
    text: 'I\'ve tried many booking platforms, but the speed of this one is unmatched. Got my IPL tickets in seconds even during peak demand!',
    event: 'IPL Semi-Final',
  },
  {
    id: 3,
    name: 'Ananya Patel',
    avatar: '👩‍🎨',
    rating: 4,
    text: 'The instant PDF ticket delivery and QR code made entry so smooth. No more waiting in long queues!',
    event: 'Coldplay Concert',
  },
];

export const stats = [
  { label: 'Events Hosted', value: '12,000+', icon: '🎪' },
  { label: 'Tickets Sold', value: '5M+', icon: '🎫' },
  { label: 'Happy Users', value: '2M+', icon: '😊' },
  { label: 'Cities', value: '50+', icon: '🏙️' },
];

// Generate seats for a section
export function generateSeats(section) {
  const seats = [];
  const bookedPercentage = 1 - (section.available / (section.rows * section.seatsPerRow));
  
  for (let row = 0; row < section.rows; row++) {
    for (let col = 0; col < section.seatsPerRow; col++) {
      const seatId = `${section.id}-${String.fromCharCode(65 + row)}${col + 1}`;
      const isBooked = Math.random() < bookedPercentage;
      seats.push({
        id: seatId,
        row: String.fromCharCode(65 + row),
        number: col + 1,
        section: section.id,
        sectionName: section.name,
        price: section.price,
        status: isBooked ? 'booked' : 'available',
      });
    }
  }
  return seats;
}
