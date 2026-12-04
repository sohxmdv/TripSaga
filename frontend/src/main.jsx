import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter, Navigate, Route, Routes, Link } from 'react-router-dom';
// Fonts are bundled from npm packages: nothing is loaded from a font CDN.
import '@fontsource-variable/fraunces';
import '@fontsource/ibm-plex-sans/400.css';
import '@fontsource/ibm-plex-sans/500.css';
import '@fontsource/ibm-plex-sans/600.css';
import '@fontsource/ibm-plex-mono/500.css';
import './styles/tokens.css';
import './styles/app.css';
import { AuthProvider, RequireRole, useAuth, homeFor } from './auth.jsx';
import Layout from './components/Layout.jsx';
import { Empty, Loading } from './components/ui.jsx';
import Login from './pages/Login.jsx';
import Book from './pages/Book.jsx';
import Trip from './pages/Trip.jsx';
import History from './pages/History.jsx';
import AdminControls from './pages/AdminControls.jsx';
import AdminBookings from './pages/AdminBookings.jsx';
import AdminInventory from './pages/AdminInventory.jsx';
import Payments from './pages/Payments.jsx';
import Receipt from './pages/Receipt.jsx';
import AdminPayments from './pages/AdminPayments.jsx';

function Home() {
  const { user, checking } = useAuth();
  if (checking) return <Loading label="Checking your session" />;
  return <Navigate to={user ? homeFor(user) : '/login'} replace />;
}

const userOnly = (el) => <RequireRole role="USER">{el}</RequireRole>;
const adminOnly = (el) => <RequireRole role="ADMIN">{el}</RequireRole>;

ReactDOM.createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/login" element={<Login />} />
          <Route path="/signup" element={<Login signup />} />
          <Route element={<RequireRole><Layout /></RequireRole>}>
            <Route path="/book" element={userOnly(<Book />)} />
            <Route path="/trips" element={userOnly(<History />)} />
            <Route path="/trips/:id" element={userOnly(<Trip />)} />
            <Route path="/admin/controls" element={adminOnly(<AdminControls />)} />
            <Route path="/admin/bookings" element={adminOnly(<AdminBookings />)} />
            <Route path="/admin/bookings/:id" element={adminOnly(<Trip admin />)} />
            <Route path="/admin/inventory" element={adminOnly(<AdminInventory />)} />
            <Route path="/payments" element={userOnly(<Payments />)} />
            <Route path="/payments/:id" element={userOnly(<Receipt />)} />
            <Route path="/admin/payments" element={adminOnly(<AdminPayments />)} />
            <Route path="/admin/payments/:id" element={adminOnly(<Receipt admin />)} />
            <Route path="*" element={<div className="page"><Empty title="Page not found" action={<Link className="btn btn-quiet" to="/">Go home</Link>} /></div>} />
          </Route>
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  </React.StrictMode>,
);
