import { createContext, useContext, useReducer, useCallback } from 'react';

const BookingContext = createContext(null);

const initialState = {
  selectedEvent: null,
  selectedSection: null,
  selectedSeats: [],
  bookingStep: 0, // 0: browse, 1: select seats, 2: review, 3: payment, 4: confirmed
  userInfo: {
    name: '',
    email: '',
    phone: '',
  },
  paymentInfo: {
    method: 'card',
    cardNumber: '',
    expiry: '',
    cvv: '',
    upiId: '',
  },
  bookingId: null,
  bookings: [], // All completed bookings
  isProcessing: false,
  lockTimer: null, // Simulates distributed lock timeout
  notifications: [],
};

function bookingReducer(state, action) {
  switch (action.type) {
    case 'SELECT_EVENT':
      return { ...state, selectedEvent: action.payload, selectedSection: null, selectedSeats: [], bookingStep: 1 };
    
    case 'SELECT_SECTION':
      return { ...state, selectedSection: action.payload, selectedSeats: [] };
    
    case 'TOGGLE_SEAT': {
      const seat = action.payload;
      const isSelected = state.selectedSeats.find(s => s.id === seat.id);
      if (isSelected) {
        return { ...state, selectedSeats: state.selectedSeats.filter(s => s.id !== seat.id) };
      }
      if (state.selectedSeats.length >= 6) return state; // Max 6 seats
      return { ...state, selectedSeats: [...state.selectedSeats, seat] };
    }
    
    case 'SET_STEP':
      return { ...state, bookingStep: action.payload };
    
    case 'UPDATE_USER_INFO':
      return { ...state, userInfo: { ...state.userInfo, ...action.payload } };
    
    case 'UPDATE_PAYMENT_INFO':
      return { ...state, paymentInfo: { ...state.paymentInfo, ...action.payload } };
    
    case 'SET_PROCESSING':
      return { ...state, isProcessing: action.payload };
    
    case 'CONFIRM_BOOKING': {
      const booking = {
        id: `BN-${Date.now().toString(36).toUpperCase()}`,
        event: state.selectedEvent,
        seats: state.selectedSeats,
        userInfo: state.userInfo,
        totalAmount: state.selectedSeats.reduce((sum, s) => sum + s.price, 0),
        bookedAt: new Date().toISOString(),
        status: 'confirmed',
        qrCode: `QR-${Math.random().toString(36).substr(2, 9).toUpperCase()}`,
      };
      return {
        ...state,
        bookingId: booking.id,
        bookings: [...state.bookings, booking],
        bookingStep: 4,
        isProcessing: false,
      };
    }
    
    case 'ADD_NOTIFICATION':
      return {
        ...state,
        notifications: [
          { id: Date.now(), ...action.payload, timestamp: new Date().toISOString() },
          ...state.notifications,
        ],
      };
    
    case 'DISMISS_NOTIFICATION':
      return {
        ...state,
        notifications: state.notifications.filter(n => n.id !== action.payload),
      };
    
    case 'RESET_BOOKING':
      return {
        ...state,
        selectedEvent: null,
        selectedSection: null,
        selectedSeats: [],
        bookingStep: 0,
        bookingId: null,
        isProcessing: false,
        paymentInfo: initialState.paymentInfo,
      };
    
    default:
      return state;
  }
}

export function BookingProvider({ children }) {
  const [state, dispatch] = useReducer(bookingReducer, initialState);

  const selectEvent = useCallback((event) => {
    dispatch({ type: 'SELECT_EVENT', payload: event });
  }, []);

  const selectSection = useCallback((section) => {
    dispatch({ type: 'SELECT_SECTION', payload: section });
  }, []);

  const toggleSeat = useCallback((seat) => {
    dispatch({ type: 'TOGGLE_SEAT', payload: seat });
  }, []);

  const setStep = useCallback((step) => {
    dispatch({ type: 'SET_STEP', payload: step });
  }, []);

  const updateUserInfo = useCallback((info) => {
    dispatch({ type: 'UPDATE_USER_INFO', payload: info });
  }, []);

  const updatePaymentInfo = useCallback((info) => {
    dispatch({ type: 'UPDATE_PAYMENT_INFO', payload: info });
  }, []);

  const processBooking = useCallback(async () => {
    dispatch({ type: 'SET_PROCESSING', payload: true });
    
    // Simulate acquiring distributed lock on selected seats
    dispatch({
      type: 'ADD_NOTIFICATION',
      payload: { type: 'info', message: '🔒 Acquiring lock on selected seats via Redis...' },
    });

    await new Promise(resolve => setTimeout(resolve, 800));

    dispatch({
      type: 'ADD_NOTIFICATION',
      payload: { type: 'success', message: '✅ Lock acquired! Processing payment...' },
    });

    await new Promise(resolve => setTimeout(resolve, 1200));

    dispatch({
      type: 'ADD_NOTIFICATION',
      payload: { type: 'info', message: '💳 Payment verified. Writing to PostgreSQL...' },
    });

    await new Promise(resolve => setTimeout(resolve, 600));

    dispatch({
      type: 'ADD_NOTIFICATION',
      payload: { type: 'info', message: '📨 Publishing event to Kafka for ticket generation...' },
    });

    await new Promise(resolve => setTimeout(resolve, 400));

    dispatch({ type: 'CONFIRM_BOOKING' });

    dispatch({
      type: 'ADD_NOTIFICATION',
      payload: { type: 'success', message: '🎫 Booking confirmed! E-ticket sent to your email.' },
    });
  }, []);

  const resetBooking = useCallback(() => {
    dispatch({ type: 'RESET_BOOKING' });
  }, []);

  const dismissNotification = useCallback((id) => {
    dispatch({ type: 'DISMISS_NOTIFICATION', payload: id });
  }, []);

  const value = {
    ...state,
    selectEvent,
    selectSection,
    toggleSeat,
    setStep,
    updateUserInfo,
    updatePaymentInfo,
    processBooking,
    resetBooking,
    dismissNotification,
  };

  return (
    <BookingContext.Provider value={value}>
      {children}
    </BookingContext.Provider>
  );
}

export function useBooking() {
  const context = useContext(BookingContext);
  if (!context) {
    throw new Error('useBooking must be used within a BookingProvider');
  }
  return context;
}
