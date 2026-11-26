import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import App from './App';
import { PayForm } from './Billing';
import { Recommendations } from './Recommendations';
import { Search } from './Search';
import { api, setToken } from './api';

vi.mock('./api', () => ({
  api: { get: vi.fn(), post: vi.fn() }, setToken: vi.fn(), problem: e => e.response?.data?.detail || 'Request failed.'
}));
const profile = {name:'Demo Member', email:'member@example.test', dob:'1990-01-01', phone:'0000000000'};
const product = {id:2,code:'P2',name:'Family Health',type:'HEALTH',termMonths:12,frequency:'MONTHLY',premium:'99.00',sumInsured:'50000.00'};
const wrap = (content, path='/') => render(<MemoryRouter initialEntries={[path]}>{content}</MemoryRouter>);
const data = async payload => ({ data:payload });
beforeEach(() => { vi.resetAllMocks(); });
afterEach(cleanup);

function login() {
  fireEvent.change(screen.getByLabelText('Email address'),{target:{value:profile.email}});
  fireEvent.change(screen.getByLabelText('Password'),{target:{value:'unit-test'}});
  fireEvent.click(screen.getByRole('button',{name:'Sign in'}));
}
describe('member portal',()=>{
  it('protects routes and handles rejected credentials without exposing server details',async()=>{
    api.post.mockRejectedValue({response:{status:401,data:{detail:'Private diagnostic'}}});
    wrap(<App/>,'/search'); login();
    expect((await screen.findByRole('alert')).textContent).toContain('Email or password was not accepted');
    expect(api.get).not.toHaveBeenCalled();
  });
  it('opens catalog, previews a registration and confirms the issued number',async()=>{
    api.get.mockImplementation(url=>data({'/me':profile,'/policies':[],'/products':[product]}[url]));
    api.post.mockImplementation((url,body)=>data({
      '/auth/login':{token:'unit-token'},
      '/policies/preview':{installmentCount:12,maturityDate:'2027-01-30',totalBasePremium:'1188.00'},
      '/policies':{number:'HDP-TEST'}
    }[url]));
    wrap(<App/>); login();
    expect(await screen.findByText(/don’t have a policy/)).toBeTruthy();
    expect(setToken).toHaveBeenCalledWith('unit-token');
    fireEvent.click(screen.getByRole('link',{name:'Register'}));
    const date = await screen.findByLabelText('Policy start date');
    fireEvent.change(date,{target:{value:'2026-01-31'}});
    fireEvent.click(screen.getByRole('button',{name:'Preview policy'}));
    expect(await screen.findByText('₹1188.00')).toBeTruthy();
    fireEvent.click(screen.getByRole('button',{name:'Confirm registration'}));
    expect(await screen.findByRole('link',{name:'HDP-TEST'})).toBeTruthy();
    expect(api.post).toHaveBeenCalledWith('/policies',{productId:2,startDate:'2026-01-31'});
    act(()=>window.dispatchEvent(new Event('session-expired')));
    expect(await screen.findByText(/session expired/)).toBeTruthy();
  });
  it('shows recommendation unavailability without fabricating products',async()=>{
    api.post.mockRejectedValue({response:{status:503}});
    wrap(<Recommendations me={profile}/>);
    fireEvent.click(screen.getByRole('button',{name:'Find recommendations'}));
    expect((await screen.findByRole('alert')).textContent).toMatch(/unavailable/);
    expect(screen.getByRole('link',{name:'Browse catalog'})).toBeTruthy();
    expect(screen.queryByRole('link',{name:'Register'})).toBeNull();
  });
  it('links recommended products to registration with the source item',async()=>{
    api.post.mockResolvedValue({data:{items:[{...product,productId:2,id:54,rank:1,rationale:'Matches requested term',suitability:'HIGH'}]}});
    wrap(<Recommendations me={profile}/>);
    fireEvent.click(screen.getByRole('button',{name:'Find recommendations'}));
    expect((await screen.findByRole('link',{name:'Register'})).getAttribute('href')).toBe('/register/2?item=54');
  });
  it('searches by number and DOB and handles an empty page',async()=>{
    api.get.mockResolvedValue({data:{number:0,totalElements:0,totalPages:0,content:[]}});
    wrap(<Search/>);
    fireEvent.change(screen.getByLabelText('Search by'),{target:{value:'both'}});
    fireEvent.change(screen.getByLabelText('Policy number'),{target:{value:'HDP-TEST'}});
    fireEvent.change(screen.getByLabelText('Date of birth'),{target:{value:profile.dob}});
    fireEvent.click(screen.getByRole('button',{name:'Search'}));
    expect(await screen.findByText('No matching policies found.')).toBeTruthy();
    expect(api.get).toHaveBeenCalledWith('/policies/search',{params:{number:'HDP-TEST',dob:profile.dob,page:0,size:10}});
  });
  it('retries an unconfirmed partial payment using the same key and amount',async()=>{
    const posted=vi.fn(), rows=[{id:5,sequence:1,status:'OVERDUE',outstanding:'110.00'},{id:6,sequence:2,status:'PAID',outstanding:'0.00'}];
    api.post.mockRejectedValueOnce(new Error('connection lost')).mockResolvedValueOnce({data:[{reference:'R1'}]});
    render(<PayForm rows={rows} base="/policies/X" onPosted={posted}/>);
    expect(screen.getByLabelText('Select installment 2').disabled).toBe(true);
    fireEvent.click(screen.getByLabelText('Select installment 1'));
    fireEvent.change(screen.getByLabelText('Amount for installment 1'),{target:{value:'20.00'}});
    fireEvent.click(screen.getByText('Record payment'));
    expect(await screen.findByRole('alert')).toBeTruthy();
    fireEvent.click(screen.getByText('Record payment'));
    await waitFor(()=>expect(posted).toHaveBeenCalledWith([{reference:'R1'}]));
    expect(api.post.mock.calls[0]).toEqual(api.post.mock.calls[1]);
    expect(api.post.mock.calls[0][1]).toEqual({method:'UPI',items:[{installmentId:5,amount:'20.00'}]});
  });
});
