import { useCallback, useEffect, useState } from 'react';
import { getFlights, getHotels } from './api.js';

/** Flights and hotels (public read-only endpoints), with lookup maps by id. */
export function useInventory() {
  const [state, setState] = useState({ flights: [], hotels: [], loading: true, error: null, loadedAt: null });

  const load = useCallback(async () => {
    setState((s) => ({ ...s, loading: true, error: null }));
    try {
      const [flights, hotels] = await Promise.all([getFlights(), getHotels()]);
      setState({ flights, hotels, loading: false, error: null, loadedAt: new Date() });
    } catch (e) {
      setState((s) => ({ ...s, loading: false, error: e.message }));
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const flightById = Object.fromEntries(state.flights.map((f) => [f.id, f]));
  const hotelById = Object.fromEntries(state.hotels.map((h) => [h.id, h]));
  return { ...state, reload: load, flightById, hotelById };
}
