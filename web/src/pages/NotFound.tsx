import { Link } from 'react-router';

export default function NotFound({ forbidden = false }: { forbidden?: boolean }) {
  return (
    <div className="card mx-auto mt-6 max-w-lg text-center">
      <h1 className="text-xl font-bold">{forbidden ? 'Not available for your role' : 'Page not found'}</h1>
      <p className="muted mt-2 text-sm">
        {forbidden ? 'Ask an admin or manager if you need this.' : 'The link may be old, or the record was removed.'}
      </p>
      <Link to="/" className="btn btn-primary mt-5">
        Back to overview
      </Link>
    </div>
  );
}
