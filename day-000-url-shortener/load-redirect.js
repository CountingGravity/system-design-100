import http from 'k6/http';
import { check } from 'k6';

export const options = {
    vus: 50,                 // 50 virtual users hitting at once
    duration: '30s',
    summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

export default function () {
    // redirects: 0 → measure YOUR server's 302, don't follow to example.com
    const res = http.get('http://localhost:8080/diwali-sale', { redirects: 0 });
    check(res, { 'is 302': (r) => r.status === 302 });
}