import React from 'react';
import { Coffee } from 'lucide-react';

interface ProductImageProps {
  imageUrl: string | null;
  alt: string;
  className?: string;
  categoryName?: string;
}

export const ProductImage: React.FC<ProductImageProps> = ({ imageUrl, alt, className = '', categoryName = '' }) => {
  const [hasError, setHasError] = React.useState(false);

  React.useEffect(() => {
    setHasError(false);
  }, [imageUrl]);

  if (!imageUrl || hasError) {
    return (
      <div className={`bg-roast/10 flex flex-col items-center justify-center text-roast/70 ${className}`} aria-label={alt}>
        <Coffee className="w-8 h-8 mb-1 text-caramel" />
        <span className="text-xs font-medium">{categoryName || 'Mộc Coffee'}</span>
      </div>
    );
  }

  return (
    <img
      src={imageUrl}
      alt={alt}
      loading="lazy"
      width={300}
      height={300}
      onError={() => setHasError(true)}
      className={`object-cover ${className}`}
    />
  );
};
