import axios from 'axios';

export const api = axios.create({ baseURL: '/api/v1', timeout: 60000 });
let token;
export function setToken(value) { token = value; }
api.interceptors.request.use(config => {
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
api.interceptors.response.use(response => response, error => {
  if (error.response?.status === 401 && token &&
      error.config?.headers?.Authorization === `Bearer ${token}`) {
    token = undefined;
    window.dispatchEvent(new Event('session-expired'));
  }
  return Promise.reject(error);
});
export function problem(e) {
  const detail = e.response?.data?.detail;
  return typeof detail === 'string' ? detail : 'The request could not be completed. Please try again.';
}
